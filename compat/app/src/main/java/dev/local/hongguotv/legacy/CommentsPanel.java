// SPDX-License-Identifier: GPL-3.0-only
package dev.local.hongguotv.legacy;

import android.app.Dialog;
import android.graphics.Color;
import android.os.Handler;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.hgtv.star.core.RequestScope;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

final class CommentsPanel {
    private static final int MAX_ROWS = 200;
    private final TvApp app;
    private final TvUi ui;
    private final String series;
    private final String episode;
    private final Handler main = new Handler();
    private final Set<String> seen = new HashSet<String>();
    private final Dialog dialog;
    private final TextView title;
    private final TextView status;
    private final TextView more;
    private final TextView switchTab;
    private final ScrollView scroll;
    private final LinearLayout rows;
    private RequestScope request;
    private boolean reviews;
    private String cursor = "";

    CommentsPanel(TvApp app, TvUi ui, String series, String episode) {
        this.app = app;
        this.ui = ui;
        this.series = series;
        this.episode = episode;
        LinearLayout layout = ui.column();
        dialog = ui.modal(layout);
        title = ui.text("本集评论", 25, Color.WHITE, true);
        layout.addView(title);
        status = ui.text("", 14, TvUi.HINT, false);
        status.setPadding(0, ui.px(7), 0, ui.px(9));
        layout.addView(status);
        scroll = new ScrollView(ui.context);
        scroll.setFocusable(true);
        scroll.setFillViewport(true);
        rows = ui.column();
        scroll.addView(rows);
        layout.addView(scroll, new LinearLayout.LayoutParams(-1, ui.px(340)));
        LinearLayout actions = ui.row();
        actions.setPadding(0, ui.px(12), 0, 0);
        more = ui.button("加载更多", () -> {
            if (request == null) load(cursor.isEmpty());
        });
        switchTab = ui.button("查看剧评", () -> {
            reviews = !reviews;
            title.setText(reviews ? "整部剧评" : "本集评论");
            switchTabLabel();
            load(true);
        });
        ui.action(actions, more, 128, 42, 10);
        ui.action(actions, switchTab, 148, 42, 10);
        ui.action(actions, ui.button("返回", () -> dialog.dismiss()), 96, 42, 10);
        layout.addView(actions);
    }

    private void switchTabLabel() { switchTab.setText(reviews ? "查看本集评论" : "查看剧评"); }

    Dialog dialog() { return dialog; }

    void show(Runnable dismissed) {
        dialog.setOnDismissListener(closed -> {
            cancel();
            dismissed.run();
        });
        ui.open(dialog, 890);
        scroll.requestFocus();
        load(true);
    }

    private void cancel() {
        if (request != null) request.cancel();
        request = null;
    }

    private void load(boolean reset) {
        if (reset) {
            cancel();
            cursor = "";
            rows.removeAllViews();
            seen.clear();
            scroll.scrollTo(0, 0);
        }
        if (request != null) return;
        final boolean selectedTab = reviews;
        final String from = cursor;
        RequestScope scope = new RequestScope();
        request = scope;
        status.setText("正在读取…");
        // Keep the focused button in place while a page is loading.
        more.setText("读取中…");
        app.discussion.execute(() -> {
            try {
                CatalogClient client = app.client();
                JSONObject result = scope.run(() -> client.comments(series, episode, selectedTab, from));
                main.post(() -> {
                    if (request != scope || !dialog.isShowing()) return;
                    request = null;
                    render(result);
                });
            } catch (Exception | LinkageError unavailable) {
                main.post(() -> {
                    if (request != scope || !dialog.isShowing()) return;
                    request = null;
                    status.setText("评论暂时无法读取，请重试");
                    more.setText("重试");
                });
            }
        });
    }

    private void render(JSONObject page) {
        JSONArray items = page.optJSONArray("items");
        if (items != null) {
            for (int index = 0; index < items.length() && seen.size() < MAX_ROWS; index++) {
                JSONObject item = items.optJSONObject(index);
                if (item == null || !seen.add(item.optString("id"))) continue;
                LinearLayout row = ui.column();
                row.setPadding(ui.px(8), ui.px(10), ui.px(12), ui.px(12));
                String author = item.optString("author");
                row.addView(ui.text((author.isEmpty() ? "红果用户" : author) + "  ·  赞 " + item.optLong("likes"),
                    14, TvUi.PRIMARY, false));
                row.addView(ui.text(item.optString("content"), 18, Color.WHITE, false));
                rows.addView(row);
            }
        }
        cursor = page.optBoolean("hasMore") && seen.size() < MAX_ROWS ? page.optString("nextCursor") : "";
        String count = seen.isEmpty() ? "暂无可显示的评论" : "已显示 " + seen.size() + " 条";
        status.setText(count + (page.optBoolean("limited") ? " · 官网公开内容" : ""));
        more.setText(cursor.isEmpty() ? "刷新" : "加载更多");
    }
}
