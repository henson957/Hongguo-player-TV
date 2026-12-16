// SPDX-License-Identifier: GPL-3.0-only
package dev.local.hongguotv.legacy;

import android.app.Application;
import com.hgtv.star.core.PlaybackQuality;
import com.hgtv.star.core.PlaybackSpeed;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class TvApp {
    private static TvApp instance;
    private final Application context;
    static synchronized TvApp get(Application context) {
        if (instance == null) instance = new TvApp(context);
        return instance;
    }
    final ExecutorService content = Executors.newFixedThreadPool(3);
    final ExecutorService artwork = Executors.newFixedThreadPool(2);
    final ExecutorService preload = Executors.newSingleThreadExecutor();
    final ExecutorService discussion = Executors.newFixedThreadPool(2);
    LocalLibrary library;
    private android.content.SharedPreferences preferences;
    private CatalogClient client;

    private TvApp(Application context) {
        this.context = context;
        preferences = context.getSharedPreferences("shorts", Application.MODE_PRIVATE);
        library = new LocalLibrary(preferences);
    }

    int quality() { return PlaybackQuality.INSTANCE.preference(preferences.getInt("quality", PlaybackQuality.AUTO)); }

    void quality(int value) { preferences.edit().putInt("quality", PlaybackQuality.INSTANCE.preference(value)).apply(); }

    float speed() { return PlaybackSpeed.INSTANCE.televisionPreference(preferences.getFloat("playback_speed", 1f)); }

    void speed(float value) { preferences.edit().putFloat("playback_speed", PlaybackSpeed.INSTANCE.televisionPreference(value)).apply(); }

    String danmakuMode() { return preferences.getString("danmaku_mode", "top"); }

    void danmakuMode(String value) { preferences.edit().putString("danmaku_mode", value).apply(); }

    synchronized CatalogClient client() throws Exception {
        if (client == null) {
            InputStream roots = context.getAssets().open("ca-bundle.pem");
            try { client = new CatalogClient(TlsClient.create(roots), DeviceDecoders.supportsHevc(), context.getCacheDir()); }
            finally { roots.close(); }
        }
        return client;
    }
}
