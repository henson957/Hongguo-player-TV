// SPDX-License-Identifier: GPL-3.0-only
package dev.local.hongguotv.legacy;

import android.content.SharedPreferences;
import com.hgtv.star.core.Series;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.json.JSONException;
import org.json.JSONObject;

final class LocalLibrary {
    private static final String FAVORITE = "favorite_";
    private static final String PROGRESS = "progress_";
    private static final int MAX_RECORDS = 100;
    private final SharedPreferences preferences;

    static final class Resume {
        final int episode;
        final int position;

        Resume(int episode, int position) { this.episode = episode; this.position = position; }
    }

    LocalLibrary(SharedPreferences preferences) { this.preferences = preferences; }

    boolean favorite(String id) { return preferences.contains(FAVORITE + id); }

    boolean toggle(Series series) {
        if (favorite(series.getId())) {
            preferences.edit().remove(FAVORITE + series.getId()).apply();
            return false;
        }
        write(FAVORITE, series, null);
        return true;
    }

    void save(Series series, int episode, int position) { write(PROGRESS, series, new Resume(episode, position)); }

    Resume resume(String id) {
        try {
            JSONObject record = new JSONObject(preferences.getString(PROGRESS + id, "{}"));
            return new Resume(record.optInt("episode"), record.optInt("position"));
        } catch (JSONException invalid) {
            return new Resume(0, 0);
        }
    }

    List<Series> list(boolean history) {
        List<Series> series = new ArrayList<Series>();
        for (JSONObject entry : records(history ? PROGRESS : FAVORITE)) series.add(Series.Companion.fromJson(entry));
        return series;
    }

    private void write(String type, Series series, Resume resume) {
        try {
            JSONObject record = series.toJson().put("saved", System.currentTimeMillis());
            if (resume != null) record.put("episode", resume.episode).put("position", resume.position);
            SharedPreferences.Editor editor = preferences.edit().putString(type + series.getId(), record.toString());
            List<JSONObject> previous = records(type);
            if (!preferences.contains(type + series.getId()) && previous.size() >= MAX_RECORDS) {
                editor.remove(type + previous.get(previous.size() - 1).optString("id"));
            }
            editor.apply();
        } catch (JSONException invalid) {
            throw new IllegalStateException("本机记录保存失败", invalid);
        }
    }

    private List<JSONObject> records(String type) {
        List<JSONObject> result = new ArrayList<JSONObject>();
        for (Map.Entry<String, ?> entry : preferences.getAll().entrySet()) {
            if (!entry.getKey().startsWith(type) || !(entry.getValue() instanceof String)) continue;
            try { result.add(new JSONObject((String) entry.getValue())); }
            catch (JSONException invalid) { continue; }
        }
        Collections.sort(result, new Comparator<JSONObject>() {
            @Override public int compare(JSONObject first, JSONObject second) {
                long a = first.optLong("saved"), b = second.optLong("saved");
                return a == b ? 0 : a > b ? -1 : 1;
            }
        });
        return result;
    }
}
