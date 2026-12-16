// SPDX-License-Identifier: GPL-3.0-only
package dev.local.hongguotv.legacy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Fixed-velocity lanes keep consecutive messages from overlapping. */
final class DanmakuTimeline {
    static final class Item {
        final String id;
        final String text;
        final long time;
        final float width;
        int lane;

        Item(String id, String text, long time, float width) {
            this.id = id;
            this.text = text;
            this.time = time;
            this.width = width;
        }
    }

    static List<Item> schedule(List<Item> incoming, int lanes, float speed, int gap) {
        if (lanes < 1 || !(speed > 0)) return Collections.emptyList();
        Collections.sort(incoming, (first, second) -> first.time < second.time ? -1 : first.time == second.time ? 0 : 1);
        double[] available = new double[lanes];
        Arrays.fill(available, Double.NEGATIVE_INFINITY);
        Set<String> ids = new HashSet<String>();
        List<Item> result = new ArrayList<Item>();
        for (Item item : incoming) {
            if (item.id.length() == 0 || item.time < 0 || !ids.add(item.id)) continue;
            int lane = -1;
            for (int index = 0; index < lanes; index++) {
                if (available[index] <= item.time && (lane < 0 || available[index] < available[lane])) lane = index;
            }
            if (lane < 0) continue;
            item.lane = lane;
            available[lane] = item.time + (item.width + gap) / speed;
            result.add(item);
        }
        return result;
    }
}
