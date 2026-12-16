// SPDX-License-Identifier: GPL-3.0-only
package dev.local.hongguotv.legacy;

import java.lang.reflect.Method;

/** MediaPlayer playback parameters arrived in API 23. Keep older systems free of those class references. */
final class NativePlaybackRate {
    private final Method getParameters;
    private final Method setParameters;
    private final Method setRate;

    private NativePlaybackRate(Method getParameters, Method setParameters, Method setRate) {
        this.getParameters = getParameters;
        this.setParameters = setParameters;
        this.setRate = setRate;
    }

    static NativePlaybackRate discover(Class<?> playerType, int apiLevel) {
        if (apiLevel < 23) return null;
        try {
            Method get = playerType.getMethod("getPlaybackParams");
            Class<?> parameterType = get.getReturnType();
            return new NativePlaybackRate(get, playerType.getMethod("setPlaybackParams", parameterType),
                parameterType.getMethod("setSpeed", float.class));
        } catch (Exception unavailable) { return null; }
        catch (LinkageError unavailable) { return null; }
    }

    boolean apply(Object player, float rate) {
        try {
            Object parameters = getParameters.invoke(player);
            setRate.invoke(parameters, rate);
            setParameters.invoke(player, parameters);
            return true;
        } catch (Exception unsupported) { return false; }
        catch (LinkageError unsupported) { return false; }
    }
}
