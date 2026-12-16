// SPDX-License-Identifier: GPL-3.0-only
package dev.local.hongguotv.legacy;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.hgtv.star.core.Detail;
import com.hgtv.star.core.PlaybackQuality;
import com.hgtv.star.core.Series;
import org.json.JSONObject;

public final class PlayerActivity extends Activity {
    private final Handler main = new Handler();
    private final Runnable saveProgress = new Runnable() {
        @Override public void run() { save(); main.postDelayed(this, 15000); }
    };
    private TvApp app;
    private TvUi ui;
    private Detail detail;
    private Series series;
    private int episode;
    private int resumePosition;
    private int quality;
    private int revision;
    private boolean active;
    private FrameLayout stage;
    private SurfaceView surface;
    private TextView pause;
    private TextView qualityButton;
    private TextView speedButton;
    private PlaybackPanel panel;
    private PlaybackFeatures features;
    private VideoSession session;
    private final Runnable hideControls = this::hideControls;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!active || panel.column.getVisibility() != View.VISIBLE || session == null) return;
            panel.time(session.position(), session.duration());
            main.postDelayed(this, 500);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        app = TvApp.get(getApplication());
        quality = app.quality();
        ui = new TvUi(this);
        try { series = Series.Companion.fromJson(new JSONObject(getIntent().getStringExtra("series"))); }
        catch (Exception invalid) { finish(); return; }
        episode = state == null ? getIntent().getIntExtra("episode", 0) : state.getInt("episode");
        resumePosition = state == null ? getIntent().getIntExtra("position", 0) : state.getInt("position");
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        stage = new FrameLayout(this);
        stage.setBackgroundColor(Color.BLACK);
        surface = new SurfaceView(this);
        surface.setFocusable(true);
        surface.setOnClickListener(view -> toggle());
        stage.addView(surface, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        panel = new PlaybackPanel(ui, false);
        panel.title.setText(series.getTitle());
        pause = ui.primary("暂停", this::toggle);
        ui.action(panel.actions, pause, 88, 43, 9);
        ui.action(panel.actions, ui.button("上一集", () -> move(-1)), 0, 43, 9);
        ui.action(panel.actions, ui.button("下一集", () -> move(1)), 0, 43, 9);
        ui.action(panel.actions, ui.button("选集", this::selectEpisode), 0, 43, 9);
        ui.action(panel.actions, ui.button("重试", () -> { if (detail == null) loadDetail(); else load(episode, position(), true); }), 0, 43, 9);
        qualityButton = ui.button("清晰度 · " + PlaybackQuality.INSTANCE.label(quality), this::selectQuality);
        ui.action(panel.options, qualityButton, 0, 37, 9);
        speedButton = ui.button(TvSettings.speedLabel(VideoSession.supportsSpeed() ? app.speed() : 1f), this::selectSpeed);
        ui.action(panel.options, speedButton, 0, 37, 9);
        features = new PlaybackFeatures(app, ui, stage, panel, () -> session,
            () -> main.removeCallbacks(hideControls), this::showControls);
        TextView help = ui.text("左右：快退/快进    菜单：控制栏    返回：收起/退出", 12, 0xff858592, false);
        help.setPadding(ui.px(14), 0, 0, 0);
        panel.options.addView(help);
        stage.addView(panel.column, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        setContentView(stage);
    }

    @Override protected void onResume() {
        super.onResume();
        if (series == null || isFinishing()) return;
        active = true;
        session = new VideoSession(app, surface, features.danmaku, new VideoSession.Events() {
            @Override public void status(String message) {
                if (message.length() == 0) {
                    String actual = session.playingQuality();
                    panel.status.setText(actual.length() == 0 ? "左右快进/快退" : "当前 " + actual + " · 左右快进/快退");
                } else panel.status.setText(message);
            }
            @Override public void failed(Throwable error) {
                panel.status.setText(TvUi.message(error, "本集暂时无法播放"));
                showControls();
                main.removeCallbacks(hideControls);
            }
            @Override public void speedChanged(float speed) { speedButton.setText(TvSettings.speedLabel(speed)); }
            @Override public void ready(int width, int height) {
                fit(surface, stage, width, height);
                if (panel.column.getVisibility() == View.VISIBLE) extendControls();
            }
            @Override public void complete() {
                if (episode + 1 < detail.getEpisodes().size()) {
                    app.library.save(series, episode + 1, 0);
                    load(episode + 1, 0, false);
                } else {
                    app.library.save(series, episode, 0);
                    panel.status.setText("已播放完毕");
                    showControls();
                    main.removeCallbacks(hideControls);
                }
            }
        });
        showControls(false);
        if (detail == null) loadDetail(); else load(episode, resumePosition, true);
        main.postDelayed(saveProgress, 15000);
    }

    private void loadDetail() {
        final int ticket = ++revision;
        panel.status.setText("正在读取分集…");
        main.removeCallbacks(hideControls);
        app.content.execute(() -> {
            try {
                Detail result = app.client().detail(series);
                main.post(() -> {
                    if (!active || ticket != revision) return;
                    detail = result;
                    series = result.getSeries();
                    load(Math.max(0, Math.min(episode, result.getEpisodes().size() - 1)), resumePosition, true);
                });
            } catch (Exception error) { detailFailure(ticket, error); }
            catch (LinkageError error) { detailFailure(ticket, error); }
        });
    }

    private void detailFailure(int ticket, Throwable failure) {
        main.post(() -> {
            if (!active || ticket != revision) return;
            panel.status.setText(TvUi.message(failure, "暂时无法读取分集"));
            showControls();
            main.removeCallbacks(hideControls);
        });
    }

    private void load(int index, int position, boolean controls) {
        if (detail == null || session == null || index < 0 || index >= detail.getEpisodes().size()) return;
        episode = index;
        resumePosition = position;
        panel.title.setText(series.getTitle() + " · 第 " + (episode + 1) + " 集 / " + detail.getEpisodes().size());
        pause.setText("暂停");
        if (controls) { showControls(controlsFocused()); main.removeCallbacks(hideControls); }
        session.load(detail, episode, position, quality);
    }

    private void move(int amount) {
        if (detail == null) return;
        int next = episode + amount;
        if (next >= 0 && next < detail.getEpisodes().size()) {
            save();
            load(next, 0, true);
        }
        showControls(controlsFocused());
    }

    private void selectEpisode() {
        if (detail == null) return;
        LinearLayout content = ui.column();
        Dialog dialog = ui.modal(content);
        ui.heading(content, series.getTitle(), 25, 17);
        EpisodeGrid episodes = new EpisodeGrid(ui, detail.getEpisodes().size(), episode, index -> {
            dialog.dismiss();
            if (index != episode) { save(); load(index, 0, true); }
        });
        content.addView(episodes.view());
        dialog.setOnDismissListener(d -> showControls());
        main.removeCallbacks(hideControls);
        ui.open(dialog, 1000);
        episodes.focusCurrent();
    }

    private void selectQuality() {
        extendControls();
        TvSettings.chooseQuality(ui, quality, value -> {
            if (value != quality) {
                quality = value;
                app.quality(value);
                qualityButton.setText("清晰度 · " + PlaybackQuality.INSTANCE.label(value));
                load(episode, position(), true);
            }
        });
    }

    private void selectSpeed() {
        VideoSession current = session;
        if (current == null) return;
        Dialog dialog = TvSettings.chooseSpeed(ui, current, () -> {
            if (active && session == current) { showControls(); speedButton.requestFocus(); }
        });
        if (dialog != null) main.removeCallbacks(hideControls);
    }

    private int position() { return session == null ? resumePosition : session.position(); }

    private void save() {
        if (session != null && session.started()) {
            int end = session.duration();
            int position = session.position();
            if (end <= 0 || position < end - 300) app.library.save(series, episode, position);
        }
    }

    private boolean controlsFocused() {
        return panel != null && panel.column.getVisibility() == View.VISIBLE && panel.column.hasFocus();
    }

    private void showControls() { showControls(true); }

    private void showControls(boolean focusButtons) {
        panel.column.setVisibility(View.VISIBLE);
        if (focusButtons) {
            if (!panel.column.hasFocus()) pause.requestFocus();
        } else if (!surface.hasFocus()) surface.requestFocus();
        main.removeCallbacks(tick);
        tick.run();
        extendControls();
    }

    private void extendControls() {
        main.removeCallbacks(hideControls);
        if (!features.dialogOpen()) main.postDelayed(hideControls, 6500);
    }

    private void hideControls() {
        panel.column.setVisibility(View.GONE);
        main.removeCallbacks(tick);
        surface.requestFocus();
    }

    private void toggle() {
        if (session != null && session.started()) pause.setText(session.toggle() ? "暂停" : "播放");
        showControls(controlsFocused());
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        boolean controls = controlsFocused();
        int seekBy = PlaybackSeek.keyDelta(event.getKeyCode(), controls);
        if (session != null && seekBy != 0) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                session.seekBy(seekBy);
                showControls(false);
            }
            return true;
        }
        if (controls && event.getAction() == KeyEvent.ACTION_DOWN) extendControls();
        return super.dispatchKeyEvent(event);
    }

    @Override public boolean onKeyDown(int key, KeyEvent event) {
        boolean picture = !controlsFocused();
        if (key == KeyEvent.KEYCODE_MENU || (picture && (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN))) {
            showControls();
            return true;
        }
        if (key == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || (picture && (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER))) {
            if (event.getRepeatCount() == 0) toggle();
            return true;
        }
        if (key == KeyEvent.KEYCODE_MEDIA_NEXT || key == KeyEvent.KEYCODE_MEDIA_PREVIOUS) {
            if (event.getRepeatCount() == 0) move(key == KeyEvent.KEYCODE_MEDIA_NEXT ? 1 : -1);
            return true;
        }
        return super.onKeyDown(key, event);
    }

    @Override public void onBackPressed() {
        if (panel.column.getVisibility() == View.VISIBLE && session != null && session.started()) hideControls();
        else finish();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("episode", episode);
        out.putInt("position", position());
    }

    @Override protected void onPause() {
        active = false;
        revision++;
        if (features != null) features.close();
        main.removeCallbacks(saveProgress);
        main.removeCallbacks(hideControls);
        main.removeCallbacks(tick);
        save();
        resumePosition = position();
        if (session != null) { session.close(); session = null; }
        super.onPause();
    }

    static void fit(SurfaceView surface, FrameLayout stage, int width, int height) {
        if (width <= 0 || height <= 0 || stage.getWidth() <= 0 || stage.getHeight() <= 0) return;
        float scale = Math.min(stage.getWidth() / (float) width, stage.getHeight() / (float) height);
        FrameLayout.LayoutParams layout = (FrameLayout.LayoutParams) surface.getLayoutParams();
        int fittedWidth = Math.max(1, Math.round(width * scale)), fittedHeight = Math.max(1, Math.round(height * scale));
        if (layout.width == fittedWidth && layout.height == fittedHeight) return;
        layout.width = fittedWidth;
        layout.height = fittedHeight;
        surface.setLayoutParams(layout);
    }
}
