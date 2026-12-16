package dev.local.hongguotv;

import com.hgtv.star.core.RequestScope;
import com.hgtv.star.core.Series;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import okhttp3.HttpUrl;

final class LibraryCovers {
    private final TvApplication app;
    private final Map<String, CachedCover> resolved = new LinkedHashMap<String, CachedCover>(32, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, CachedCover> oldest) { return size() > 256; }
    };

    LibraryCovers(TvApplication app) { this.app = app; }

    static String normalize(String value) {
        String url = value.trim().replace("\\/", "/").replace("&amp;", "&");
        if (url.startsWith("//")) url = "https:" + url;
        HttpUrl parsed = HttpUrl.parse(url);
        if (parsed == null || !parsed.username().isEmpty() || !parsed.password().isEmpty()) return "";
        return parsed.newBuilder().scheme("https").build().toString();
    }

    synchronized String cached(String id) {
        CachedCover entry = resolved.get(id);
        return entry == null ? "" : entry.url;
    }

    String resolve(String id, String failed, Series known) {
        if (!id.matches("[0-9]{1,30}")) return "";
        String candidate = normalize(known == null ? "" : known.getCover());
        if (!candidate.isEmpty() && !candidate.equals(failed)) return remember(id, candidate);
        synchronized (this) {
            CachedCover entry = resolved.get(id);
            if (entry != null && System.nanoTime() - entry.loadedAt < TimeUnit.MINUTES.toNanos(5)) {
                return entry.url.equals(failed) ? "" : entry.url;
            }
        }
        try {
            candidate = RequestScope.Companion.withDeadline(System.nanoTime() + TimeUnit.SECONDS.toNanos(4),
                () -> normalize(app.repository.detail(id).getSeries().getCover()));
        } catch (Exception ignored) {
            candidate = "";
        }
        return remember(id, candidate.equals(failed) ? "" : candidate);
    }

    private synchronized String remember(String id, String url) {
        resolved.put(id, new CachedCover(url));
        return url;
    }

    private static final class CachedCover {
        final String url;
        final long loadedAt = System.nanoTime();
        CachedCover(String url) { this.url = url; }
    }
}
