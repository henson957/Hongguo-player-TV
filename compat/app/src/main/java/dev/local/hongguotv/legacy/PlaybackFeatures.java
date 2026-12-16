// SPDX-License-Identifier: GPL-3.0-only
package dev.local.hongguotv.legacy;

import android.app.AlertDialog;
import android.app.Dialog;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.util.Arrays;

final class PlaybackFeatures {
    interface CurrentSession { VideoSession get(); }

    private static final String[] MODES = {"hidden", "single", "top", "full"};
    private static final String[] LABELS = {"关闭弹幕", "单行弹幕", "上方弹幕", "全屏弹幕"};
    private static final String[] BUTTON_LABELS = {"弹幕 · 关", "弹幕 · 单行", "弹幕 · 上方", "弹幕 · 全屏"};
    final DanmakuOverlay danmaku;
    private final TvApp app;
    private final TvUi ui;
    private final CurrentSession currentSession;
    private final Runnable holdControls;
    private final Runnable showControls;
    private final TextView danmakuButton;
    private final TextView commentsButton;
    private Dialog dialog;

    PlaybackFeatures(TvApp app, TvUi ui, FrameLayout stage, PlaybackPanel panel, CurrentSession currentSession,
                     Runnable holdControls, Runnable showControls) {
        this.app = app;
        this.ui = ui;
        this.currentSession = currentSession;
        this.holdControls = holdControls;
        this.showControls = showControls;
        danmaku = new DanmakuOverlay(app, ui);
        stage.addView(danmaku, new FrameLayout.LayoutParams(-1, -1));
        danmakuButton = ui.button(menuLabel(), this::chooseDanmaku);
        commentsButton = ui.button("评论", this::showComments);
        ui.action(panel.options, danmakuButton, 0, 37, 9);
        ui.action(panel.options, commentsButton, 0, 37, 9);
    }

    private int selectedMode() {
        int selected = Arrays.asList(MODES).indexOf(app.danmakuMode());
        return selected < 0 ? 2 : selected;
    }

    private String menuLabel() {
        return BUTTON_LABELS[selectedMode()];
    }

    private void chooseDanmaku() {
        if (dialog != null) return;
        AlertDialog menu = new AlertDialog.Builder(ui.context).setTitle("弹幕显示")
            .setSingleChoiceItems(LABELS, selectedMode(), (choice, index) -> {
                app.danmakuMode(MODES[index]);
                danmakuButton.setText(menuLabel());
                danmaku.modeChanged();
                choice.dismiss();
            }).setNegativeButton("返回", null).create();
        dialog = menu;
        holdControls.run();
        menu.setOnDismissListener(closed -> restore(menu, danmakuButton));
        menu.show();
    }

    private void showComments() {
        if (dialog != null) return;
        VideoSession session = currentSession.get();
        if (session == null || session.episodeId() == null) {
            ui.notice("请等分集加载完成");
            return;
        }
        CommentsPanel panel = new CommentsPanel(app, ui, session.seriesId(), session.episodeId());
        Dialog comments = panel.dialog();
        dialog = comments;
        holdControls.run();
        int revision = session.pauseForComments();
        panel.show(() -> {
            if (dialog != comments) return;
            if (currentSession.get() == session) session.resumeAfterComments(revision);
            restore(comments, commentsButton);
        });
    }

    private void restore(Dialog dismissed, TextView control) {
        if (dialog != dismissed) return;
        dialog = null;
        showControls.run();
        control.requestFocus();
    }

    boolean dialogOpen() { return dialog != null; }

    void close() {
        Dialog visible = dialog;
        dialog = null;
        if (visible != null) visible.dismiss();
    }
}
