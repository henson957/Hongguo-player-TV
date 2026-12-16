// SPDX-License-Identifier: GPL-3.0-only
package dev.local.hongguotv.legacy;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

final class PlaybackPanel {
    final LinearLayout column;
    final LinearLayout actions;
    final LinearLayout options;
    final TextView title;
    final TextView status;
    final TextView description;
    private final TextView clock;
    private final Progress progress;

    PlaybackPanel(TvUi ui, boolean summary) {
        column = ui.column();
        column.setPadding(ui.px(26), ui.px(20), ui.px(26), ui.px(18));
        column.setBackgroundDrawable(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] {0x00101014, 0xee101014, TvUi.BLACK}));
        title = ui.text("", 23, Color.WHITE, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        column.addView(title);
        description = summary ? ui.text("", 15, 0xffd2ccd5, false) : null;
        if (description != null) {
            description.setMaxLines(2);
            description.setEllipsize(TextUtils.TruncateAt.END);
            column.addView(description, new LinearLayout.LayoutParams(-1, -2));
        }
        LinearLayout info = ui.row();
        info.setGravity(Gravity.CENTER_VERTICAL);
        status = ui.text("", 14, 0xffb6b6c2, false);
        info.addView(status, new LinearLayout.LayoutParams(0, -2, 1));
        clock = ui.text("", 14, 0xffa0a0af, false);
        info.addView(clock);
        column.addView(info, new LinearLayout.LayoutParams(-1, ui.px(25)));
        progress = new Progress(ui);
        column.addView(progress, new LinearLayout.LayoutParams(-1, ui.px(21)));
        actions = ui.row();
        actions.setGravity(Gravity.CENTER_VERTICAL);
        column.addView(actions);
        options = ui.row();
        options.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(-1, -2);
        second.topMargin = ui.px(8);
        column.addView(options, second);
    }

    void time(int position, int duration) {
        progress.fill = duration > 0 ? Math.max(0, Math.min(1, position / (float) duration)) : 0;
        progress.invalidate();
        clock.setText(duration > 0 ? timeLabel(position) + " / " + timeLabel(duration) : "");
    }

    private static String timeLabel(int millis) {
        int seconds = Math.max(0, millis / 1000);
        return String.format(Locale.US, "%02d:%02d", seconds / 60, seconds % 60);
    }

    private final class Progress extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bounds = new RectF();
        private final int thickness;
        private float fill;

        Progress(TvUi ui) {
            super(column.getContext());
            thickness = ui.px(4);
        }

        @Override protected void onDraw(Canvas canvas) {
            float y = (getHeight() - thickness) / 2f;
            bounds.set(0, y, getWidth(), y + thickness);
            paint.setColor(0xff494550);
            canvas.drawRoundRect(bounds, thickness, thickness, paint);
            if (fill > 0) {
                bounds.right = fill * getWidth();
                paint.setColor(TvUi.PRIMARY);
                canvas.drawRoundRect(bounds, thickness, thickness, paint);
            }
        }
    }
}
