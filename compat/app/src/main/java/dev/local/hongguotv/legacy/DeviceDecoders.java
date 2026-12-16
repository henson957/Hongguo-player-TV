// SPDX-License-Identifier: GPL-3.0-only
package dev.local.hongguotv.legacy;

import android.os.Build;
import java.lang.reflect.Method;

final class DeviceDecoders {
    static boolean supportsHevc() {
        if (Build.VERSION.SDK_INT < 16) return false;
        try {
            Class<?> listType = Class.forName("android.media.MediaCodecList");
            Class<?> codecType = Class.forName("android.media.MediaCodecInfo");
            return supportsHevc(listType, codecType);
        } catch (Exception | LinkageError unavailable) {
            return false;
        }
    }

    static boolean supportsHevc(Class<?> listType, Class<?> codecType) throws Exception {
        // KitKat televisions can advertise a vendor HEVC decoder via the API 16 codec list.
        int count = (Integer) listType.getMethod("getCodecCount").invoke(null);
        Method codecAt = listType.getMethod("getCodecInfoAt", int.class);
        Method isEncoder = codecType.getMethod("isEncoder");
        Method types = codecType.getMethod("getSupportedTypes");
        for (int index = 0; index < count; index++) {
            Object codec = codecAt.invoke(null, index);
            if (Boolean.TRUE.equals(isEncoder.invoke(codec))) continue;
            for (String type : (String[]) types.invoke(codec)) {
                if ("video/hevc".equalsIgnoreCase(type) || "video/h265".equalsIgnoreCase(type)) return true;
            }
        }
        return false;
    }
}
