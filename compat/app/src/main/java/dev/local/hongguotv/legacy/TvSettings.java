// SPDX-License-Identifier: GPL-3.0-only
package dev.local.hongguotv.legacy;

import android.app.Dialog;
import android.graphics.Color;
import android.os.Build;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.hgtv.star.core.PlaybackQuality;
import com.hgtv.star.core.PlaybackSpeed;

final class TvSettings {
    interface Quality { void choose(int value); }

    static void show(TvUi ui, TvApp app) {
        LinearLayout content = ui.column();
        Dialog dialog = ui.modal(content);
        ui.heading(content, "设置", 28, 18);
        LinearLayout video = ui.row();
        video.setGravity(Gravity.CENTER_VERTICAL);
        video.setPadding(ui.px(20), ui.px(18), ui.px(20), ui.px(18));
        video.setBackgroundDrawable(ui.rounded(TvUi.PANEL, 0xff2c2c35, 11));
        LinearLayout label = ui.column();
        ui.heading(label, "短剧清晰度", 20, 8);
        label.addView(ui.text("自动选择最高可播放清晰度，也可手动设定", 15, TvUi.HINT, false));
        video.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        TextView quality = ui.button("", null);
        quality.setText(PlaybackQuality.INSTANCE.label(app.quality()));
        quality.setOnClickListener(view -> chooseQuality(ui, app.quality(), value -> {
            app.quality(value);
            quality.setText(PlaybackQuality.INSTANCE.label(value));
        }));
        ui.action(video, quality, 94, 44, 12);
        content.addView(video);
        TextView about = ui.text("Android " + Build.VERSION.RELEASE + " · 收藏和续看记录保存在本机", 15, TvUi.HINT, false);
        about.setPadding(0, ui.px(19), 0, 0);
        content.addView(about);
        LinearLayout footer = ui.row();
        footer.setGravity(Gravity.RIGHT);
        ui.action(footer, ui.button("返回", () -> dialog.dismiss()), 84, 46, 0);
        content.addView(footer);
        ui.open(dialog, 870);
        quality.requestFocus();
    }

    static Dialog chooseQuality(TvUi ui, int selected, Quality callback) {
        LinearLayout content = ui.column();
        Dialog dialog = ui.modal(content);
        ui.heading(content, "清晰度", 25, 17);
        LinearLayout row = ui.row();
        TextView first = null;
        for (int value : PlaybackQuality.INSTANCE.getChoices()) {
            TextView choice = ui.chip(PlaybackQuality.INSTANCE.label(value), selected == value, () -> {
                dialog.dismiss();
                callback.choose(value);
            });
            if (first == null || value == selected) first = choice;
            ui.action(row, choice, 110, 46, 10);
        }
        TextView back = ui.button("返回", () -> dialog.dismiss());
        back.setTextColor(Color.WHITE);
        ui.action(row, back, 84, 46, 10);
        content.addView(row);
        ui.open(dialog, 650);
        if (first != null) first.requestFocus();
        return dialog;
    }

    static String speedLabel(float value) { return "倍速 · " + PlaybackSpeed.INSTANCE.label(value); }

    static Dialog chooseSpeed(TvUi ui, VideoSession session, Runnable onDismiss) {
        if (!VideoSession.supportsSpeed()) {
            ui.notice("当前系统的播放器仅提供 1×");
            return null;
        }
        LinearLayout content = ui.column();
        Dialog dialog = ui.modal(content);
        ui.heading(content, "播放倍速", 25, 17);
        LinearLayout row = ui.row();
        TextView first = null;
        float selected = session.speed();
        for (float value : PlaybackSpeed.INSTANCE.getTelevisionOptions()) {
            String label = PlaybackSpeed.INSTANCE.label(value);
            TextView choice = ui.chip(label, selected == value, () -> {
                if (!session.setSpeed(value)) {
                    ui.notice("这台设备无法使用 " + label + " 播放当前视频");
                    return;
                }
                dialog.dismiss();
            });
            if (first == null || selected == value) first = choice;
            ui.action(row, choice, 99, 46, 10);
        }
        content.addView(row);
        LinearLayout footer = ui.row();
        footer.setGravity(Gravity.RIGHT);
        ui.action(footer, ui.button("返回", () -> dialog.dismiss()), 84, 46, 0);
        LinearLayout.LayoutParams slot = new LinearLayout.LayoutParams(-1, -2);
        slot.topMargin = ui.px(13);
        content.addView(footer, slot);
        dialog.setOnDismissListener(d -> onDismiss.run());
        ui.open(dialog, 730);
        if (first != null) first.requestFocus();
        return dialog;
    }
}
