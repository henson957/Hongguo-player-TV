// SPDX-License-Identifier: GPL-3.0-only
package dev.local.hongguotv.legacy;

import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

final class EpisodeGrid {
    private static final int COLUMNS = 10;
    private static final int PAGE_SIZE = 30;

    interface Selection { void choose(int episode); }

    private final TvUi ui;
    private final LinearLayout content;
    private final LinearLayout rows;
    private final TextView previous;
    private final TextView next;
    private final TextView counters;
    private final int count;
    private final int activeEpisode;
    private final Selection selection;
    private View initial;
    private int page;

    EpisodeGrid(TvUi ui, int count, int activeEpisode, Selection selection) {
        this.ui = ui;
        this.count = count;
        this.activeEpisode = activeEpisode;
        this.selection = selection;
        page = activeEpisode / PAGE_SIZE;
        content = ui.column();
        LinearLayout header = ui.row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(ui.text("选集 · 共 " + count + " 集", 19, Color.WHITE, true), new LinearLayout.LayoutParams(0, -2, 1));
        previous = ui.button("上一页", 15, TvUi.PANEL, 8, false, () -> movePage(-1));
        next = ui.button("下一页", 15, TvUi.PANEL, 8, false, () -> movePage(1));
        counters = ui.text("", 15, TvUi.MUTED, false);
        counters.setGravity(Gravity.CENTER);
        ui.action(header, previous, 73, 36, 0);
        ui.action(header, counters, 55, 36, 0);
        ui.action(header, next, 73, 36, 0);
        content.addView(header, new LinearLayout.LayoutParams(-1, ui.px(39)));
        rows = ui.column();
        LinearLayout.LayoutParams groups = new LinearLayout.LayoutParams(-1, -2);
        groups.topMargin = ui.px(10);
        content.addView(rows, groups);
        drawPage();
    }

    LinearLayout view() { return content; }

    void focusCurrent() { if (initial != null) initial.requestFocus(); }

    private void movePage(int offset) {
        int target = page + offset;
        if (target < 0 || target >= pages()) return;
        page = target;
        drawPage();
        if (!(offset < 0 ? previous : next).isEnabled()) focusCurrent();
    }

    private int pages() { return Math.max(1, (count + PAGE_SIZE - 1) / PAGE_SIZE); }

    private void drawPage() {
        previous.setEnabled(page > 0);
        previous.setTextColor(previous.isEnabled() ? TvUi.MUTED : 0xff686878);
        next.setEnabled(page + 1 < pages());
        next.setTextColor(next.isEnabled() ? TvUi.MUTED : 0xff686878);
        counters.setText((page + 1) + " / " + pages());
        rows.removeAllViews();
        initial = null;
        int start = page * PAGE_SIZE;
        LinearLayout row = null;
        for (int cell = 0; cell < PAGE_SIZE; cell++) {
            if (cell % COLUMNS == 0) {
                row = ui.row();
                LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(-1, ui.px(43));
                if (cell > 0) line.topMargin = ui.px(10);
                rows.addView(row, line);
            }
            int index = start + cell;
            View view;
            if (index >= count) view = new View(content.getContext());
            else {
                TextView episode = ui.button(Integer.toString(index + 1), 17, TvUi.PANEL, 7, false, () -> selection.choose(index));
                episode.setPadding(0, 0, 0, 0);
                episode.setTextColor(index == activeEpisode ? TvUi.ACCENT : 0xffd2ccd5);
                episode.setSelected(index == activeEpisode);
                if (initial == null || index == activeEpisode) initial = episode;
                view = episode;
            }
            LinearLayout.LayoutParams slot = new LinearLayout.LayoutParams(0, -1, 1);
            if (cell % COLUMNS != 0) slot.leftMargin = ui.px(10);
            row.addView(view, slot);
        }
    }
}
