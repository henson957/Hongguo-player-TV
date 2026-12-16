// SPDX-License-Identifier: GPL-3.0-only
package dev.local.hongguotv.legacy;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.hgtv.star.core.CatalogPage;
import com.hgtv.star.core.CategoryCatalog;
import com.hgtv.star.core.CategoryGroup;
import com.hgtv.star.core.CategoryTag;
import com.hgtv.star.core.ContentType;
import com.hgtv.star.core.Detail;
import com.hgtv.star.core.PlaybackQuality;
import com.hgtv.star.core.RequestScope;
import com.hgtv.star.core.Series;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import okhttp3.Request;
import okhttp3.Response;

public final class MainActivity extends Activity {
    private static final int HOME = 0, CATALOG = 1, HISTORY = 2, FAVORITES = 3, SEARCH = 4;
    private static final int HOME_VIDEO = 230;
    private static final String[] REAL_TOPICS = {"", "romance", "period", "comeback", "costume", "urban", "cute-kids", "suspense", "family", "comedy"};
    private static final String[] COMIC_TOPICS = {"", "creative", "fantasy", "drama", "apocalypse", "wealthy-family", "wonder"};
    private static final String[] AI_TOPICS = {"", "creative", "fantasy", "drama", "apocalypse", "sci-fi"};
    private final TextView[] nav = new TextView[4];
    private final List<Series> items = new ArrayList<Series>();
    private final List<Series> feed = new ArrayList<Series>();
    private final Map<String, Series> known = new LinkedHashMap<String, Series>();
    private final Map<String, Bitmap> covers = new LinkedHashMap<String, Bitmap>(24, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Bitmap> entry) { return size() > 24; }
    };
    private TvApp app;
    private TvUi ui;
    private FrameLayout page;
    private LinearLayout body;
    private LinearLayout grid;
    private TextView footer;
    private TextView homeNotice;
    private SurfaceView homeVideo;
    private PlaybackPanel homePanel;
    private PlaybackFeatures homeFeatures;
    private TextView homePause;
    private TextView homeQuality;
    private TextView homeSpeed;
    private TextView homeEpisodes;
    private Detail homeDetail;
    private VideoSession preview;
    private PinyinTitles pinyin;
    private ContentType type = ContentType.SHORT;
    private String category = ContentType.SHORT.getCatalog();
    private int screen = HOME;
    private int pageNumber;
    private int generation;
    private int feedPosition;
    private int feedEpisode;
    private int feedPage = 1;
    private int previewRevision;
    private boolean loading;
    private boolean hasMore;
    private boolean moreFeed = true;
    private boolean appendFocus;
    private boolean active;
    private String search = "";
    private RequestScope searchRequest;
    private final Handler clock = new Handler();
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (homePanel == null || homePanel.column.getVisibility() != View.VISIBLE || preview == null) return;
            homePanel.time(preview.position(), preview.duration());
            clock.postDelayed(this, 500);
        }
    };
    private final Runnable hideHome = this::hideHomePanel;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        app = TvApp.get(getApplication());
        ui = new TvUi(this);
        pinyin = new PinyinTitles(() -> {
            try { return PinyinTitles.read(getAssets().open("pinyin.tsv")); }
            catch (Exception missing) { return Collections.emptyMap(); }
        });
        LinearLayout frame = ui.row();
        frame.setBackgroundColor(TvUi.BLACK);
        LinearLayout sidebar = ui.column();
        sidebar.setBackgroundColor(TvUi.SIDE);
        sidebar.setPadding(ui.px(14), ui.px(21), ui.px(14), ui.px(26));
        LinearLayout brand = ui.row();
        brand.setGravity(Gravity.CENTER_VERTICAL);
        brand.setPadding(ui.px(7), 0, 0, ui.px(14));
        ImageView mark = new ImageView(this);
        mark.setImageResource(getApplicationInfo().icon);
        brand.addView(mark, new LinearLayout.LayoutParams(ui.px(36), ui.px(36)));
        LinearLayout name = ui.column();
        name.addView(ui.text("吃个包子", 22, Color.WHITE, true));
        TextView edition = ui.text("电 视 版", 12, 0xff797986, false);
        edition.setPadding(0, ui.px(3), 0, 0);
        name.addView(edition);
        LinearLayout.LayoutParams nameSlot = new LinearLayout.LayoutParams(-2, -2);
        nameSlot.leftMargin = ui.px(11);
        brand.addView(name, nameSlot);
        sidebar.addView(brand, new LinearLayout.LayoutParams(-1, ui.px(79)));
        String[] names = {"⌂    首页", "⌕    吃个包子", "◷    历史", "☆    收藏"};
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            nav[i] = navigation(names[i], () -> open(index));
            nav[i].setId(200 + i);
            LinearLayout.LayoutParams slot = new LinearLayout.LayoutParams(-1, ui.px(48));
            slot.bottomMargin = ui.px(8);
            sidebar.addView(nav[i], slot);
        }
        nav[HOME].setNextFocusRightId(HOME_VIDEO);
        sidebar.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1));
        sidebar.addView(navigation("⚙    设置", this::settings), new LinearLayout.LayoutParams(-1, ui.px(48)));
        TextView version = ui.text("3.0.3 · 兼容模式", 12, 0xff686878, false);
        version.setPadding(ui.px(14), ui.px(13), 0, 0);
        sidebar.addView(version);
        frame.addView(sidebar, new LinearLayout.LayoutParams(ui.px(196), -1));
        page = new FrameLayout(this);
        frame.addView(page, new LinearLayout.LayoutParams(0, -1, 1));
        setContentView(frame);
        open(HOME);
        nav[HOME].requestFocus();
    }

    private TextView navigation(String label, Runnable action) {
        TextView view = ui.button(label, 18, Color.TRANSPARENT, 9, true, action);
        view.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);
        view.setPadding(ui.px(17), 0, 0, 0);
        view.setTextColor(new ColorStateList(new int[][] {
            new int[] {android.R.attr.state_focused}, new int[] {android.R.attr.state_selected}, new int[0]
        }, new int[] {Color.WHITE, TvUi.ACCENT, TvUi.MUTED}));
        return view;
    }

    private void open(int next) {
        closePreview();
        cancelSearch();
        screen = next;
        generation++;
        pageNumber = 0;
        loading = false;
        hasMore = true;
        appendFocus = false;
        items.clear();
        nav[HOME].setNextFocusRightId(screen == HOME ? HOME_VIDEO : View.NO_ID);
        for (int i = 0; i < nav.length; i++) nav[i].setSelected(i == (screen == SEARCH ? CATALOG : screen));
        page.removeAllViews();
        if (screen == HOME) { showHome(); return; }
        body = ui.column();
        body.setPadding(ui.px(32), ui.px(32), ui.px(32), ui.px(22));
        page.addView(body, new FrameLayout.LayoutParams(-1, -1));
        showCatalog();
        if (screen == HISTORY || screen == FAVORITES) renderLocal();
        else loadPage();
    }

    private void showHome() {
        FrameLayout stage = new FrameLayout(this);
        stage.setBackgroundColor(Color.BLACK);
        page.addView(stage, new FrameLayout.LayoutParams(-1, -1));
        SurfaceView picture = new SurfaceView(this);
        homeVideo = picture;
        picture.setId(HOME_VIDEO);
        picture.setFocusable(true);
        picture.setContentDescription("首页短剧推荐");
        picture.setOnClickListener(v -> showHomePanel());
        picture.setOnKeyListener(this::homeKey);
        stage.addView(picture, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        homeNotice = ui.text("正在加载推荐…", 14, Color.WHITE, false);
        homeNotice.setPadding(ui.px(14), ui.px(9), ui.px(14), ui.px(9));
        homeNotice.setBackgroundDrawable(ui.rounded(0xcc17171d, 0, 8));
        FrameLayout.LayoutParams noticeSlot = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        noticeSlot.topMargin = ui.px(20);
        stage.addView(homeNotice, noticeSlot);
        homePanel = new PlaybackPanel(ui, true);
        homePause = ui.primary("暂停", this::toggleHome);
        ui.action(homePanel.actions, homePause, 88, 43, 9);
        ui.action(homePanel.actions, ui.button("上一集", () -> navigatePreview(-1)), 0, 43, 9);
        ui.action(homePanel.actions, ui.button("下一集", () -> navigatePreview(1)), 0, 43, 9);
        homeEpisodes = ui.button("选集", this::chooseHomeEpisodes);
        ui.action(homePanel.actions, homeEpisodes, 0, 43, 9);
        ui.action(homePanel.actions, ui.button("详情", () -> {
            if (!feed.isEmpty()) showDetail(feed.get(feedPosition));
        }), 0, 43, 9);
        ui.action(homePanel.actions, ui.button("重试", () -> {
            if (feed.isEmpty()) loadFeed(); else showRecommendation();
        }), 0, 43, 9);
        homeQuality = ui.button("清晰度 · " + PlaybackQuality.INSTANCE.label(app.quality()), this::chooseHomeQuality);
        ui.action(homePanel.options, homeQuality, 0, 37, 9);
        homeSpeed = ui.button(TvSettings.speedLabel(VideoSession.supportsSpeed() ? app.speed() : 1f), this::chooseHomeSpeed);
        ui.action(homePanel.options, homeSpeed, 0, 37, 9);
        homeFeatures = new PlaybackFeatures(app, ui, stage, homePanel, () -> preview,
            () -> clock.removeCallbacks(hideHome), this::showHomePanel);
        TextView help = ui.text("左右快退/快进 · 上下换剧 · 返回侧栏", 12, TvUi.HINT, false);
        help.setPadding(ui.px(14), 0, 0, 0);
        homePanel.options.addView(help);
        homePanel.column.setVisibility(View.GONE);
        stage.addView(homePanel.column, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        preview = new VideoSession(app, picture, homeFeatures.danmaku, new VideoSession.Events() {
            @Override public void status(String message) { homeStatus(message); }
            @Override public void failed(Throwable error) {
                homePause.setText("播放");
                String message = TvUi.message(error, "暂时无法播放");
                homeStatus(message + " · 按下键换剧");
            }
            @Override public void speedChanged(float speed) { homeSpeed.setText(TvSettings.speedLabel(speed)); }
            @Override public void ready(int width, int height) { PlayerActivity.fit(picture, stage, width, height); }
            @Override public void complete() {
                if (homeDetail != null && feedEpisode + 1 < homeDetail.getEpisodes().size()) navigatePreview(1);
                else homeStatus("本剧已播完 · 下键看下一部");
            }
        });
        if (feed.isEmpty()) loadFeed();
        else if (active) showRecommendation();
    }

    private void loadFeed() {
        if (loading || screen != HOME || !moreFeed) return;
        loading = true;
        final int ticket = generation;
        final int requested = feedPage;
        if (feed.isEmpty()) homeStatus("正在加载推荐…");
        app.content.execute(() -> {
            try {
                CatalogPage result = app.client().home(requested);
                runOnUiThread(() -> {
                    if (ticket != generation || isFinishing()) return;
                    loading = false;
                    int oldSize = feed.size();
                    feedPage = requested + 1;
                    moreFeed = result.getHasMore() && feedPage <= 20 && !result.getItems().isEmpty();
                    List<String> identifiers = new ArrayList<String>();
                    for (Series item : feed) identifiers.add(item.getId());
                    for (Series item : result.getItems()) if (!identifiers.contains(item.getId())) {
                        feed.add(item);
                        identifiers.add(item.getId());
                    }
                    remember(result.getItems());
                    if (feed.size() > oldSize) { feedPosition = oldSize; feedEpisode = 0; showRecommendation(); }
                    else homeStatus(moreFeed ? "下键继续加载推荐" : "暂时没有更多推荐");
                });
            } catch (Exception error) { feedError(ticket, error); }
            catch (LinkageError error) { feedError(ticket, error); }
        });
    }

    private void feedError(int ticket, Throwable error) {
        runOnUiThread(() -> {
            if (ticket != generation || isFinishing()) return;
            loading = false;
            homeStatus(TvUi.message(error, "推荐暂时无法加载") + " · 按确认键打开重试");
        });
    }

    private void moveFeed(int offset) {
        int next = feedPosition + offset;
        if (next >= 0 && next < feed.size()) {
            feedPosition = next;
            feedEpisode = 0;
            showRecommendation();
        } else if (offset > 0 && moreFeed) loadFeed();
    }

    private void showRecommendation() {
        if (feed.isEmpty()) { if (!loading) homeStatus("暂无推荐 · 按确认键打开重试"); return; }
        Series chosen = feed.get(feedPosition);
        if (preview == null || !active) return;
        preview.clear();
        homeDetail = null;
        homePanel.title.setText(chosen.getTitle());
        homePanel.description.setText(chosen.getDescription());
        homeStatus("正在获取播放地址…");
        final int ticket = ++previewRevision;
        app.content.execute(() -> {
            try {
                Detail result = app.client().detail(chosen);
                runOnUiThread(() -> {
                    if (preview == null || ticket != previewRevision || !active) return;
                    homeDetail = result;
                    feedEpisode = Math.min(feedEpisode, result.getEpisodes().size() - 1);
                    playPreview();
                });
            } catch (Exception error) { previewError(ticket); }
            catch (LinkageError error) { previewError(ticket); }
        });
    }

    private void previewError(int ticket) {
        runOnUiThread(() -> {
            if (preview != null && ticket == previewRevision && active) homePlaybackFailed();
        });
    }

    private void homePlaybackFailed() {
        homePause.setText("播放");
        homeStatus("暂时无法播放 · 按确认键打开重试，或按下键换剧");
    }

    private void playPreview() { playPreview(0); }

    private void playPreview(int position) {
        if (homeDetail == null || preview == null) return;
        homePanel.title.setText(homeDetail.getSeries().getTitle() + " · 第 " + (feedEpisode + 1) + " 集");
        homePanel.description.setText(homeDetail.getSeries().getDescription());
        homePause.setText("暂停");
        preview.load(homeDetail, feedEpisode, position, app.quality());
    }

    private void navigatePreview(int offset) {
        if (homeDetail == null) return;
        int next = feedEpisode + offset;
        if (next >= 0 && next < homeDetail.getEpisodes().size()) { feedEpisode = next; playPreview(); }
    }

    private void homeStatus(String message) {
        if (homePanel == null || homeNotice == null) return;
        String actual = message.length() == 0 && preview != null ? preview.playingQuality() : "";
        homePanel.status.setText(actual.length() == 0 ? message : "当前 " + actual);
        homeNotice.setText(message);
        homeNotice.setVisibility(message.length() == 0 || homePanel.column.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
    }

    private boolean homeKey(View view, int key, KeyEvent event) {
        int delta = PlaybackSeek.keyDelta(key, false);
        if (delta != 0) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && preview != null && preview.started()) {
                preview.seekBy(delta);
                showHomePanel(false);
            }
            return true;
        }
        Runnable action;
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_UP: action = () -> moveFeed(-1); break;
            case KeyEvent.KEYCODE_DPAD_DOWN: action = () -> moveFeed(1); break;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_MENU: action = this::showHomePanel; break;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: action = this::toggleHome; break;
            default: return false;
        }
        if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) action.run();
        return true;
    }

    private void showHomePanel() { showHomePanel(true); }

    private void showHomePanel(boolean focusButtons) {
        if (homePanel == null || preview == null) return;
        homeQuality.setText("清晰度 · " + PlaybackQuality.INSTANCE.label(app.quality()));
        homePanel.column.setVisibility(View.VISIBLE);
        homeNotice.setVisibility(View.GONE);
        if (focusButtons) {
            if (!homePanel.column.hasFocus()) homePause.requestFocus();
        } else if (!homeVideo.hasFocus()) homeVideo.requestFocus();
        clock.removeCallbacks(tick);
        tick.run();
        extendHomePanel();
    }

    private void extendHomePanel() {
        clock.removeCallbacks(hideHome);
        if (homeFeatures == null || !homeFeatures.dialogOpen()) clock.postDelayed(hideHome, 6500);
    }

    private void hideHomePanel() {
        if (homePanel == null || homePanel.column.getVisibility() != View.VISIBLE) return;
        boolean focused = homePanel.column.hasFocus();
        homePanel.column.setVisibility(View.GONE);
        clock.removeCallbacks(tick);
        if (focused) homeVideo.requestFocus();
        homeStatus(homeNotice.getText().toString());
    }

    private void toggleHome() {
        if (preview == null) return;
        if (preview.started()) homePause.setText(preview.toggle() ? "暂停" : "播放");
        else if (feed.isEmpty()) loadFeed(); else showRecommendation();
        showHomePanel(homePanel.column.hasFocus());
    }

    private void chooseHomeQuality() {
        VideoSession activePreview = preview;
        if (activePreview == null) return;
        Dialog dialog = TvSettings.chooseQuality(ui, app.quality(), value -> {
            if (value == app.quality()) return;
            app.quality(value);
            if (preview == activePreview && homeDetail != null) playPreview(activePreview.position());
        });
        dialog.setOnDismissListener(d -> {
            if (preview == activePreview) { showHomePanel(); homeQuality.requestFocus(); }
        });
        clock.removeCallbacks(hideHome);
    }

    private void chooseHomeEpisodes() {
        Detail current = homeDetail;
        if (current == null) return;
        LinearLayout content = ui.column();
        Dialog dialog = ui.modal(content);
        ui.heading(content, current.getSeries().getTitle(), 25, 17);
        EpisodeGrid episodes = new EpisodeGrid(ui, current.getEpisodes().size(), feedEpisode, index -> {
            dialog.dismiss();
            if (homeDetail == current && index != feedEpisode) { feedEpisode = index; playPreview(); }
        });
        content.addView(episodes.view());
        dialog.setOnDismissListener(d -> {
            if (screen == HOME && preview != null) { showHomePanel(); homeEpisodes.requestFocus(); }
        });
        clock.removeCallbacks(hideHome);
        ui.open(dialog, 1000);
        episodes.focusCurrent();
    }

    private void chooseHomeSpeed() {
        VideoSession activePreview = preview;
        if (activePreview == null) return;
        Dialog dialog = TvSettings.chooseSpeed(ui, activePreview, () -> {
            if (preview == activePreview) { showHomePanel(); homeSpeed.requestFocus(); }
        });
        if (dialog != null) clock.removeCallbacks(hideHome);
    }

    private void showCatalog() {
        LinearLayout header = ui.row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        String title = screen == HISTORY ? "观看历史" : screen == FAVORITES ? "我的收藏" : screen == SEARCH ? "红果短剧搜索结果" : "红果短剧";
        header.addView(ui.text(title, 28, Color.WHITE, true), new LinearLayout.LayoutParams(0, -2, 1));
        if (screen == CATALOG || screen == SEARCH) addSearch(header);
        else header.addView(ui.text("记录保存在这台电视上", 15, TvUi.HINT, false));
        LinearLayout.LayoutParams headerSlot = new LinearLayout.LayoutParams(-1, ui.px(48));
        headerSlot.bottomMargin = ui.px(20);
        body.addView(header, headerSlot);
        if (screen == CATALOG) showFilters();
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        grid = ui.column();
        scroll.addView(grid, new ScrollView.LayoutParams(-1, -2));
        body.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        footer = ui.button("加载更多", this::loadPage);
    }

    private void addSearch(LinearLayout header) {
        EditText query = ui.field("片名、全拼或首字母", search);
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        query.setFilters(new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(80)});
        Runnable searchAction = () -> searchFor(query.getText().toString());
        query.setOnEditorActionListener((view, action, event) -> {
            if (action == EditorInfo.IME_NULL && event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER) {
                if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) searchAction.run();
                return true;
            }
            if (action != EditorInfo.IME_ACTION_SEARCH && action != EditorInfo.IME_ACTION_DONE) return false;
            searchAction.run();
            return true;
        });
        ui.action(header, query, 345, 48, 0);
        ui.action(header, ui.primary("搜索", searchAction), 84, 48, 10);
        ui.action(header, ui.button("遥控键盘", () -> keyboard(query.getText().toString())), 114, 48, 10);
    }

    private void searchFor(String input) {
        String value = input.trim();
        if (value.length() == 0) return;
        search = value.substring(0, Math.min(80, value.length()));
        InputMethodManager keyboard = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(page.getWindowToken(), 0);
        open(SEARCH);
    }

    private void showFilters() {
        LinearLayout genres = filterRow("体裁");
        for (ContentType option : new ContentType[] {ContentType.SHORT, ContentType.COMIC, ContentType.AI}) {
            String label = option == ContentType.SHORT ? "真人剧" : option.getLabel();
            TextView button = ui.chip(label, type == option, () -> {
                if (type == option) return;
                type = option;
                filter(option.getCatalog(), "type-" + option.getStoredValue());
            });
            button.setTag("type-" + option.getStoredValue());
            ui.action(genres, button, 0, 36, 5);
        }
        CategoryGroup group = CategoryCatalog.INSTANCE.groupOf(type.getCatalog());
        if (group != null) {
            LinearLayout tags = filterRow("主题");
            for (String topic : type == ContentType.SHORT ? REAL_TOPICS : type == ContentType.COMIC ? COMIC_TOPICS : AI_TOPICS) {
                String path = topic.isEmpty() ? type.getCatalog() : type.getCatalog() + "/" + topic;
                for (CategoryTag tag : group.getTags()) if (tag.getPath().equals(path)) {
                    TextView button = ui.chip(tag.getLabel(), category.equals(path), () -> {
                        if (!category.equals(path)) filter(path, path);
                    });
                    button.setTag(path);
                    ui.action(tags, button, 0, 36, 4);
                    break;
                }
            }
        }
        View gap = new View(this);
        body.addView(gap, new LinearLayout.LayoutParams(1, ui.px(12)));
    }

    private LinearLayout filterRow(String label) {
        LinearLayout row = ui.row();
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(ui.text(label, 15, TvUi.HINT, false), new LinearLayout.LayoutParams(ui.px(46), -2));
        LinearLayout.LayoutParams slot = new LinearLayout.LayoutParams(-1, ui.px(36));
        slot.bottomMargin = ui.px(11);
        body.addView(row, slot);
        return row;
    }

    private void filter(String path, String focus) {
        category = path;
        open(CATALOG);
        View next = body.findViewWithTag(focus);
        if (next != null) next.requestFocus();
    }

    private void renderLocal() {
        items.addAll(app.library.list(screen == HISTORY));
        hasMore = false;
        renderItems();
    }

    private void loadPage() {
        if (loading || !hasMore || screen == HOME || screen == HISTORY || screen == FAVORITES) return;
        loading = true;
        footer.setText("正在加载…");
        if (footer.getParent() == null) grid.addView(footer, new LinearLayout.LayoutParams(-1, ui.px(52)));
        final int ticket = generation, current = screen, requested = pageNumber + 1;
        final String selected = category;
        final String query = search;
        final RequestScope scope = current == SEARCH ? new RequestScope() : null;
        final List<Series> snapshot = scope == null ? Collections.<Series>emptyList() : new ArrayList<Series>(known.values());
        if (scope != null) searchRequest = scope;
        app.content.execute(() -> {
            try {
                CatalogClient client = app.client();
                CatalogPage result = scope == null ? client.catalog(selected, requested)
                    : scope.run(() -> client.search(query, requested, pinyin, snapshot));
                runOnUiThread(() -> {
                    if (ticket != generation || isFinishing()) return;
                    loading = false;
                    pageNumber = requested;
                    hasMore = result.getHasMore() && items.size() < 80;
                    remember(result.getItems());
                    for (Series item : result.getItems()) {
                        boolean exists = false;
                        for (Series existing : items) if (existing.getId().equals(item.getId())) { exists = true; break; }
                        if (!exists) items.add(item);
                    }
                    renderItems();
                });
            } catch (Exception error) { pageError(ticket, error); }
            catch (LinkageError error) { pageError(ticket, error); }
        });
    }

    private void cancelSearch() {
        if (searchRequest != null) searchRequest.cancel();
        searchRequest = null;
    }

    private void pageError(int ticket, Throwable error) {
        runOnUiThread(() -> {
            if (ticket != generation || isFinishing()) return;
            loading = false;
            footer.setText(TvUi.message(error, "暂时无法加载") + " · 重试");
        });
    }

    private void remember(List<Series> result) {
        for (Series item : result) known.put(item.getId(), item);
        while (known.size() > 300) known.remove(known.keySet().iterator().next());
    }

    private void renderItems() {
        boolean restore = footer.hasFocus() || appendFocus;
        appendFocus = false;
        int firstNew = grid.getTag() instanceof Integer ? (Integer) grid.getTag() : 0;
        grid.removeView(footer);
        for (int i = firstNew; i < items.size(); i++) {
            LinearLayout row;
            if (i % 5 == 0) { row = ui.row(); grid.addView(row); }
            else row = (LinearLayout) grid.getChildAt(grid.getChildCount() - 1);
            View card = card(items.get(i), i);
            LinearLayout.LayoutParams slot = new LinearLayout.LayoutParams(ui.px(190), -2);
            if (i % 5 != 0) slot.leftMargin = ui.px(17);
            slot.bottomMargin = ui.px(25);
            row.addView(card, slot);
            if (restore && i == firstNew) card.requestFocus();
        }
        grid.setTag(items.size());
        if (hasMore) {
            footer.setText(items.isEmpty() ? "暂无匹配 · 继续查找" : "加载更多");
            grid.addView(footer, new LinearLayout.LayoutParams(-1, ui.px(52)));
            if (restore && items.size() == firstNew) footer.requestFocus();
        } else if (items.isEmpty()) {
            TextView none = ui.text(screen == HISTORY ? "还没有观看记录" : screen == FAVORITES ? "还没有收藏" : "没有找到相关短剧", 22, TvUi.MUTED, true);
            none.setGravity(Gravity.CENTER);
            grid.addView(none, new LinearLayout.LayoutParams(-1, ui.px(260)));
        }
    }

    private View card(Series series, int index) {
        FrameLayout tile = new FrameLayout(this);
        LinearLayout card = ui.column();
        tile.addView(card, new FrameLayout.LayoutParams(-1, -2));
        tile.setForeground(ui.posterFocus());
        tile.setFocusable(true);
        tile.setOnClickListener(v -> showDetail(series));
        if (index % 5 == 0) tile.setNextFocusLeftId(nav[screen == SEARCH ? CATALOG : screen].getId());
        tile.setOnKeyListener((view, key, event) -> {
            if (key != KeyEvent.KEYCODE_DPAD_DOWN || event.getAction() != KeyEvent.ACTION_DOWN
                || screen != CATALOG || !hasMore || index / 5 < (items.size() - 1) / 5) return false;
            appendFocus = true;
            loadPage();
            return true;
        });
        FrameLayout artwork = new FrameLayout(this);
        TvUi.Poster image = ui.poster(series.getTitle());
        artwork.addView(image, new FrameLayout.LayoutParams(-1, -1));
        if (!series.getBadge().isEmpty()) {
            View shade = new View(this);
            shade.setBackgroundDrawable(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x00000000, 0x99000000}));
            artwork.addView(shade, new FrameLayout.LayoutParams(-1, ui.px(68), Gravity.BOTTOM));
            TextView badge = ui.text(series.getBadge(), 12, Color.WHITE, false);
            FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.RIGHT);
            corner.setMargins(0, 0, ui.px(9), ui.px(10));
            artwork.addView(badge, corner);
        }
        card.addView(artwork, new LinearLayout.LayoutParams(-1, ui.px(234)));
        TextView title = ui.text(series.getTitle(), 17, Color.WHITE, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams heading = new LinearLayout.LayoutParams(-1, ui.px(24));
        heading.topMargin = ui.px(8);
        card.addView(title, heading);
        TextView metadata = ui.text(series.getTags(), 13, 0xff777789, false);
        metadata.setSingleLine(true);
        metadata.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(metadata, new LinearLayout.LayoutParams(-1, ui.px(18)));
        cover(series.getCover(), image);
        return tile;
    }

    private void cover(String address, TvUi.Poster image) {
        if (!address.startsWith("https://")) return;
        Bitmap cached = covers.get(address);
        if (cached != null) { image.image(cached); return; }
        app.artwork.execute(() -> {
            Response result = null;
            try {
                result = app.client().http.newCall(new Request.Builder().url(address).build()).execute();
                if (!result.isSuccessful() || result.body() == null || result.body().contentLength() > 1500000) return;
                InputStream input = result.body().byteStream();
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                for (int count; (count = input.read(buffer)) != -1; ) {
                    if (bytes.size() + count > 1500000) return;
                    bytes.write(buffer, 0, count);
                }
                byte[] data = bytes.toByteArray();
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(data, 0, data.length, options);
                options.inSampleSize = 1;
                while (options.outWidth / options.inSampleSize > 200 || options.outHeight / options.inSampleSize > 270) options.inSampleSize *= 2;
                options.inJustDecodeBounds = false;
                options.inPreferredConfig = Bitmap.Config.RGB_565;
                Bitmap bitmap = BitmapFactory.decodeByteArray(data, 0, data.length, options);
                if (bitmap != null) runOnUiThread(() -> {
                    if (!isFinishing() && image.getWindowToken() != null) { covers.put(address, bitmap); image.image(bitmap); }
                });
            } catch (Exception ignored) { }
            finally { if (result != null) result.close(); }
        });
    }

    private void showDetail(Series item) {
        previewRevision++;
        if (preview != null) preview.clear();
        hideHomePanel();
        final int ticket = generation;
        LinearLayout content = ui.column();
        Dialog progress = ui.modal(content);
        TextView message = ui.text("正在加载剧集…", 22, Color.WHITE, true);
        content.addView(message);
        LinearLayout actions = ui.row();
        LinearLayout.LayoutParams actionSlot = new LinearLayout.LayoutParams(-1, -2);
        actionSlot.topMargin = ui.px(18);
        content.addView(actions, actionSlot);
        TextView retry = ui.primary("重试", () -> {
            progress.setOnDismissListener(null);
            progress.dismiss();
            showDetail(item);
        });
        ui.action(actions, retry, 0, 46, 12);
        retry.setVisibility(View.GONE);
        TextView back = ui.button("返回", () -> progress.dismiss());
        ui.action(actions, back, 0, 46, 12);
        progress.setOnDismissListener(dialog -> resumeHome());
        ui.open(progress, 550);
        back.requestFocus();
        app.content.execute(() -> {
            try {
                Detail detail = app.client().detail(item);
                runOnUiThread(() -> {
                    if (!progress.isShowing() || ticket != generation || isFinishing()) return;
                    progress.setOnDismissListener(null);
                    progress.dismiss();
                    detailDialog(detail);
                });
            } catch (Exception error) { detailError(progress, message, retry, error); }
            catch (LinkageError error) { detailError(progress, message, retry, error); }
        });
    }

    private void detailError(Dialog progress, TextView message, TextView retry, Throwable error) {
        runOnUiThread(() -> {
            if (!progress.isShowing() || isFinishing()) return;
            message.setText(TvUi.message(error, "暂时无法打开"));
            retry.setVisibility(View.VISIBLE);
            retry.requestFocus();
        });
    }

    private void resumeHome() { if (screen == HOME && active) showRecommendation(); }

    private void detailDialog(Detail detail) {
        Series series = detail.getSeries();
        LocalLibrary.Resume resume = app.library.resume(series.getId());
        int count = detail.getEpisodes().size();
        int index = Math.max(0, Math.min(resume.episode, count - 1));
        LinearLayout content = ui.column();
        Dialog dialog = ui.modal(content);
        boolean wasFavorite = app.library.favorite(series.getId());
        dialog.setOnDismissListener(d -> {
            if (screen == FAVORITES && wasFavorite != app.library.favorite(series.getId())) open(FAVORITES);
            resumeHome();
        });
        EpisodeGrid.Selection choose = selected -> {
            dialog.setOnDismissListener(null);
            dialog.dismiss();
            play(detail, selected, selected == index ? resume.position : 0);
        };
        FrameLayout hero = new FrameLayout(this);
        LinearLayout columns = ui.row();
        hero.addView(columns, new FrameLayout.LayoutParams(-1, -1));
        TvUi.Poster poster = ui.poster(series.getTitle());
        columns.addView(poster, new LinearLayout.LayoutParams(ui.px(170), ui.px(227)));
        LinearLayout info = ui.column();
        LinearLayout.LayoutParams infoSlot = new LinearLayout.LayoutParams(0, -1, 1);
        infoSlot.leftMargin = ui.px(28);
        columns.addView(info, infoSlot);
        TextView title = ui.text(series.getTitle(), 27, Color.WHITE, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(0, 0, ui.px(40), 0);
        info.addView(title);
        TextView countLabel = ui.text(series.getBadge().length() == 0 ? "共 " + count + " 集" : series.getBadge(), 15, TvUi.HINT, false);
        LinearLayout.LayoutParams countSlot = new LinearLayout.LayoutParams(-1, -2);
        countSlot.topMargin = ui.px(10);
        info.addView(countLabel, countSlot);
        String description = series.getDescription();
        if (description.length() == 0) description = series.getTags();
        if (description.length() == 0) description = "选择下方剧集开始播放。";
        TextView summary = ui.text(description, 17, TvUi.MUTED, false);
        summary.setMaxLines(3);
        summary.setEllipsize(TextUtils.TruncateAt.END);
        summary.setLineSpacing(ui.px(5), 1f);
        LinearLayout.LayoutParams summarySlot = new LinearLayout.LayoutParams(-1, -2);
        summarySlot.topMargin = ui.px(12);
        summarySlot.bottomMargin = ui.px(17);
        info.addView(summary, summarySlot);
        LinearLayout actions = ui.row();
        String playLabel = index > 0 || resume.position > 0 ? "▶ 续看第 " + (index + 1) + " 集" : "▶ 开始观看";
        ui.action(actions, ui.primary(playLabel, () -> choose.choose(index)), 163, 48, 14);
        TextView favorite = ui.button(wasFavorite ? "★ 已收藏" : "☆ 收藏", null);
        favorite.setOnClickListener(view -> {
            boolean saved = app.library.toggle(series);
            favorite.setText(saved ? "★ 已收藏" : "☆ 收藏");
        });
        ui.action(actions, favorite, 99, 48, 14);
        info.addView(actions);
        TextView close = ui.button("×", 22, Color.TRANSPARENT, 8, false, () -> dialog.dismiss());
        close.setContentDescription("关闭详情");
        close.setPadding(0, 0, 0, 0);
        hero.addView(close, new FrameLayout.LayoutParams(ui.px(35), ui.px(35), Gravity.TOP | Gravity.RIGHT));
        LinearLayout.LayoutParams heroSlot = new LinearLayout.LayoutParams(-1, ui.px(250));
        heroSlot.bottomMargin = ui.px(18);
        content.addView(hero, heroSlot);
        EpisodeGrid episodes = new EpisodeGrid(ui, count, index, choose);
        content.addView(episodes.view());
        ui.open(dialog, 1000);
        cover(series.getCover(), poster);
        episodes.focusCurrent();
    }

    private void play(Detail detail, int episode, int position) {
        closePreview();
        startActivity(new Intent(this, PlayerActivity.class).putExtra("series", detail.getSeries().toJson().toString())
            .putExtra("episode", episode).putExtra("position", position));
    }

    private void keyboard(String current) {
        LinearLayout keys = ui.column();
        Dialog dialog = ui.modal(keys);
        ui.heading(keys, "遥控键盘", 24, 14);
        EditText field = ui.field("片名、全拼或首字母", current);
        field.setFilters(new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(80)});
        LinearLayout.LayoutParams inputSlot = new LinearLayout.LayoutParams(-1, ui.px(49));
        inputSlot.bottomMargin = ui.px(14);
        keys.addView(field, inputSlot);
        TextView first = null;
        for (String letters : new String[] {"ABCDEFGHI", "JKLMNOPQR", "STUVWXYZ1", "234567890"}) {
            LinearLayout row = ui.row();
            for (int i = 0; i < letters.length(); i++) {
                final String letter = letters.substring(i, i + 1);
                TextView key = ui.button(letter, 20, TvUi.PANEL, 8, true, () -> field.append(letter.toLowerCase(java.util.Locale.US)));
                if (first == null) first = key;
                LinearLayout.LayoutParams slot = new LinearLayout.LayoutParams(0, -1, 1);
                if (i != 0) slot.leftMargin = ui.px(8);
                row.addView(key, slot);
            }
            LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(-1, ui.px(44));
            line.bottomMargin = ui.px(8);
            keys.addView(row, line);
        }
        LinearLayout edits = ui.row();
        edits.setGravity(Gravity.RIGHT);
        ui.action(edits, ui.button("退格", () -> {
            if (field.length() > 0) field.getText().delete(field.length() - 1, field.length());
        }), 80, 48, 10);
        ui.action(edits, ui.button("清空", () -> field.setText("")), 80, 48, 10);
        ui.action(edits, ui.button("关闭", () -> dialog.dismiss()), 80, 48, 10);
        ui.action(edits, ui.primary("搜索", () -> {
            String value = field.getText().toString().trim();
            if (value.length() > 0) { dialog.dismiss(); searchFor(value); }
        }), 84, 48, 10);
        LinearLayout.LayoutParams editSlot = new LinearLayout.LayoutParams(-1, -2);
        editSlot.topMargin = ui.px(8);
        keys.addView(edits, editSlot);
        dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        ui.open(dialog, 650);
        if (first != null) first.requestFocus();
    }

    private void settings() {
        TvSettings.show(ui, app);
    }

    private void closePreview() {
        previewRevision++;
        clock.removeCallbacks(tick);
        clock.removeCallbacks(hideHome);
        if (homeFeatures != null) { homeFeatures.close(); homeFeatures = null; }
        if (preview != null) { preview.close(); preview = null; }
    }

    @Override protected void onResume() {
        super.onResume();
        active = true;
        if (screen == HOME && preview == null) open(HOME);
        else if (screen == HOME) showRecommendation();
        else if (screen == HISTORY || screen == FAVORITES) open(screen);
    }

    @Override protected void onPause() { active = false; closePreview(); super.onPause(); }

    @Override protected void onDestroy() { cancelSearch(); super.onDestroy(); }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (screen == HOME && homePanel != null && homePanel.column.hasFocus() && event.getAction() == KeyEvent.ACTION_DOWN) extendHomePanel();
        return super.dispatchKeyEvent(event);
    }

    @Override public void onBackPressed() {
        if (screen == SEARCH) { open(CATALOG); nav[CATALOG].requestFocus(); }
        else if (screen != HOME) { open(HOME); nav[HOME].requestFocus(); }
        else if (homePanel != null && homePanel.column.hasFocus()) hideHomePanel();
        else if (homeVideo != null && homeVideo.hasFocus()) {
            hideHomePanel();
            nav[HOME].requestFocus();
        }
        else {
            LinearLayout content = ui.column();
            Dialog dialog = ui.modal(content);
            ui.heading(content, "退出吃个包子？", 25, 20);
            LinearLayout actions = ui.row();
            ui.action(actions, ui.primary("继续观看", () -> dialog.dismiss()), 0, 48, 12);
            ui.action(actions, ui.button("退出", () -> { dialog.dismiss(); finish(); }), 0, 48, 12);
            content.addView(actions);
            ui.open(dialog, 550);
        }
    }
}
