// SPDX-License-Identifier: GPL-3.0-only
package dev.local.hongguotv.legacy;

import android.view.KeyEvent;

/** Keeps remote key presses cumulative while MediaPlayer is still seeking. */
final class PlaybackSeek {
    static final int NONE = -1;
    private int desired = NONE;
    private int inFlight = NONE;

    static int keyDelta(int key, boolean controlsFocused) {
        if (controlsFocused) return 0;
        if (key == KeyEvent.KEYCODE_DPAD_LEFT) return -10000;
        if (key == KeyEvent.KEYCODE_DPAD_RIGHT) return 10000;
        return 0;
    }

    int position(int reported) { return desired == NONE ? reported : desired; }

    int moveBy(int delta, int reported, int duration) {
        int base = position(reported);
        return moveTo((long) base + delta, base, duration);
    }

    int moveTo(long target, int current, int duration) {
        if (duration <= 0) return NONE;
        int next = (int) Math.min(Math.max(0L, target), Math.max(0, duration - 300));
        if (inFlight != NONE) {
            desired = next;
            return NONE;
        }
        if (next == current) return NONE;
        desired = next;
        inFlight = next;
        return next;
    }

    int complete() {
        if (inFlight == NONE) return NONE;
        if (inFlight != desired) {
            inFlight = desired;
            return inFlight;
        }
        clear();
        return NONE;
    }

    void clear() { desired = inFlight = NONE; }
}
