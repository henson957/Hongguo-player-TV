// SPDX-License-Identifier: GPL-3.0-only
package dev.local.hongguotv;

final class RuntimeRoute {
    static String home(int sdk) {
        return sdk < 23 ? "dev.local.hongguotv.legacy.MainActivity" : "dev.local.hongguotv.ModernActivity";
    }
}
