// SPDX-License-Identifier: GPL-3.0-only
package dev.local.hongguotv.legacy;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Handler;
import android.view.View;
import com.hgtv.star.core.RequestScope;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

final class DanmakuOverlay extends View {
    private static final long WINDOW = 30000;
    private final TvApp app;
    private final TvUi ui;
    private final Handler main = new Handler();
    private final Runnable refresh = this::refresh;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Map<Long, JSONObject> windows = new LinkedHashMap<Long, JSONObject>();
    private final Map<Long, RequestScope> pending = new HashMap<Long, RequestScope>();
    private final Set<Long> failed = new HashSet<Long>();
    private List<DanmakuTimeline.Item> items = Collections.emptyList();
    private VideoSession session;
    private String series;
    private String episode;
    private long previousPosition;
    private long drawingPosition;
    private float velocity;
    private final float rowHeight;

    DanmakuOverlay(TvApp app, TvUi ui) {
        super(ui.context);
        this.app = app;
        this.ui = ui;
        fill.setTextSize(ui.px(22));
        fill.setColor(0xdcffffff);
        stroke.set(fill);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(ui.px(3));
        stroke.setColor(0xff19101a);
        rowHeight = ui.px(34);
    }

    void showEpisode(VideoSession session, String series, String episode) {
        clear();
        this.session = session;
        this.series = series;
        this.episode = episode;
        refresh();
    }

    void modeChanged() {
        resetWindows();
        refresh();
    }

    void clear() {
        session = null;
        resetWindows();
    }

    private void resetWindows() {
        main.removeCallbacks(refresh);
        for (RequestScope scope : pending.values()) scope.cancel();
        pending.clear();
        failed.clear();
        windows.clear();
        items = Collections.emptyList();
        previousPosition = -1;
        invalidate();
    }

    private void refresh() {
        if (session == null || "hidden".equals(app.danmakuMode())) return;
        long position = session.position();
        long duration = session.duration();
        if (previousPosition >= 0 && Math.abs(position - previousPosition) > 2500) resetWindows();
        previousPosition = position;
        drawingPosition = position;
        if (duration > 0) {
            long start = position / WINDOW * WINDOW;
            if (start > 0 && position - start < 12000) cover(start - WINDOW, start, duration);
            cover(start, Math.min(duration, start + WINDOW), duration);
            if (position - start > 15000 && start + WINDOW < duration) {
                cover(start + WINDOW, Math.min(duration, start + 2 * WINDOW), duration);
            }
        }
        invalidate();
        main.postDelayed(refresh, items.isEmpty() || !session.playing() ? 300 : 50);
    }

    private void cover(long from, long end, long duration) {
        long start = from;
        while (start < end) {
            JSONObject data = windows.get(start);
            if (data == null) {
                fetch(start, duration);
                return;
            }
            long next = data.optLong("nextMS", end);
            if (next <= start) return;
            start = next;
        }
    }

    private void fetch(long start, long duration) {
        if (pending.containsKey(start) || failed.contains(start) || pending.size() >= 3) return;
        RequestScope scope = new RequestScope();
        pending.put(start, scope);
        String seriesId = series;
        String episodeId = episode;
        app.discussion.execute(() -> {
            try {
                CatalogClient client = app.client();
                JSONObject data = scope.run(() -> client.danmaku(seriesId, episodeId, start, duration));
                main.post(() -> {
                    if (pending.get(start) != scope) return;
                    pending.remove(start);
                    windows.put(start, data);
                    while (windows.size() > 6) windows.remove(windows.keySet().iterator().next());
                    rebuild();
                });
            } catch (Exception | LinkageError unavailable) {
                main.post(() -> {
                    if (pending.get(start) != scope) return;
                    pending.remove(start);
                    failed.add(start);
                });
            }
        });
    }

    @Override protected void onSizeChanged(int w, int h, int previousWidth, int previousHeight) { rebuild(); }

    private void rebuild() {
        String mode = app.danmakuMode();
        boolean full = "full".equals(mode);
        int lanes = "single".equals(mode) ? 1
            : Math.max(1, Math.min(full ? 12 : 5, (int) (getHeight() * (full ? .78f : .35f) / rowHeight)));
        velocity = (getWidth() + ui.px(200)) / 9000f;
        List<DanmakuTimeline.Item> values = new ArrayList<DanmakuTimeline.Item>();
        for (JSONObject window : windows.values()) {
            JSONArray rows = window.optJSONArray("items");
            if (rows == null) continue;
            for (int index = 0; index < rows.length(); index++) {
                JSONObject row = rows.optJSONObject(index);
                if (row == null) continue;
                String message = row.optString("text");
                if (message.length() > 100) message = message.substring(0, 100) + "…";
                values.add(new DanmakuTimeline.Item(row.optString("id"), message, row.optLong("timeMS", -1),
                    fill.measureText(message)));
            }
        }
        items = DanmakuTimeline.schedule(values, lanes, velocity, ui.px(36));
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (session == null || items.isEmpty()) return;
        for (DanmakuTimeline.Item item : items) {
            if (item.time > drawingPosition) break;
            float x = getWidth() - (drawingPosition - item.time) * velocity;
            if (x + item.width < 0) continue;
            float baseline = rowHeight * (item.lane + 1);
            canvas.drawText(item.text, x, baseline, stroke);
            canvas.drawText(item.text, x, baseline, fill);
        }
    }
}
