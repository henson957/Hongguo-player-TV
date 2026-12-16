// SPDX-License-Identifier: GPL-3.0-only
package dev.local.hongguotv.legacy;

import com.hgtv.star.core.BatchPlaybackResolver;
import com.hgtv.star.core.AppCommentPages;
import com.hgtv.star.core.CatalogPage;
import com.hgtv.star.core.ContentRepository;
import com.hgtv.star.core.ContentType;
import com.hgtv.star.core.Detail;
import com.hgtv.star.core.PublicComments;
import com.hgtv.star.core.RankBoard;
import com.hgtv.star.core.RemoteVideo;
import com.hgtv.star.core.RequestScope;
import com.hgtv.star.core.Series;
import com.hgtv.star.core.StreamInfo;
import com.hgtv.star.core.TimedComments;
import com.hgtv.star.core.TvMetadata;
import com.hgtv.star.core.MetadataResult;
import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import okhttp3.OkHttpClient;
import org.json.JSONException;
import org.json.JSONObject;

final class CatalogClient {
    final OkHttpClient http;
    final ContentRepository repository;
    final BatchPlaybackResolver resolver;
    private final ContentRepository discussionRepository;
    private final TimedComments danmaku;
    private final AppCommentPages comments;
    private final PublicComments publicComments;
    private long nextDiscussionRegistration;
    private final TvMetadata metadata;
    private static final class Recent {
        final Detail value;
        final long until;
        Recent(Detail detail, boolean stale) {
            value = detail;
            until = System.nanoTime() + TimeUnit.SECONDS.toNanos(stale ? 60 : 300);
        }
    }
    private final Map<String, Recent> details = new LinkedHashMap<String, Recent>(16, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Recent> entry) { return size() > 12; }
    };

    CatalogClient(OkHttpClient http, boolean allowHevc) {
        this(http, allowHevc, null);
    }

    CatalogClient(OkHttpClient http, boolean allowHevc, File cache) {
        this.http = http;
        metadata = cache == null ? null : new TvMetadata(new File(cache, "compat-metadata-v1"), System::currentTimeMillis);
        repository = new ContentRepository(http, System::currentTimeMillis);
        resolver = new BatchPlaybackResolver(repository, System::currentTimeMillis, allowHevc);
        discussionRepository = new ContentRepository(http, System::currentTimeMillis);
        danmaku = new TimedComments(discussionRepository);
        comments = new AppCommentPages(discussionRepository);
        publicComments = new PublicComments(http);
    }

    CatalogPage home(int page) {
        if (metadata == null) return repository.rank(page, RankBoard.REAL);
        return metadata.page("rank:real", page, () -> repository.rank(page, RankBoard.REAL)).getValue();
    }

    CatalogPage catalog(ContentType type, int page) { return catalog(type.getCatalog(), page); }

    CatalogPage catalog(String category, int page) {
        if (metadata == null) return repository.category(category, page);
        return metadata.page("category:" + category, page, () -> repository.category(category, page)).getValue();
    }

    CatalogPage search(String text, int page, PinyinTitles pinyin, List<Series> known) {
        return new CatalogSearch(this, pinyin, text).read(page, known);
    }

    Detail detail(Series series) throws IOException {
        synchronized (details) {
            Recent cached = details.get(series.getId());
            if (cached != null && System.nanoTime() - cached.until < 0) return cached.value;
        }
        MetadataResult<Detail> result = metadata == null
            ? new MetadataResult<>(resolver.detail(series.getId()), false)
            : metadata.detail("", series.getId(), () -> resolver.detail(series.getId()));
        Detail detail = result.getValue();
        if (detail.getEpisodes().isEmpty()) throw new IOException("未找到可选分集");
        synchronized (details) { details.put(series.getId(), new Recent(detail, result.getStale())); }
        return detail;
    }

    StreamInfo stream(Detail detail, int index, int quality, Set<String> rejected) {
        List<String> episodes = detail.getEpisodes();
        List<String> ahead = index + 1 < episodes.size()
            ? Collections.singletonList(episodes.get(index + 1)) : Collections.<String>emptyList();
        return resolver.resolve(detail.getSeries().getId(), episodes.get(index), ahead, quality, false,
            rejected, detail.getContentType(), detail.getVideoPlatform());
    }

    StreamInfo preloadStream(Detail detail, int index, int quality) {
        // The shorter speculative route omits the third line that can carry later episodes.
        return stream(detail, index, quality, Collections.<String>emptySet());
    }

    private synchronized void ensureDiscussionDevice() {
        RequestScope.Companion.ensureActive();
        if (!discussionRepository.getDeviceIdentity().isEmpty()) return;
        long now = System.nanoTime();
        if (nextDiscussionRegistration != 0 && now - nextDiscussionRegistration < 0) {
            throw new IllegalStateException("评论服务暂时无法注册设备");
        }
        if (discussionRepository.registerDevice() == null) {
            RequestScope.Companion.ensureActive();
            nextDiscussionRegistration = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
            throw new IllegalStateException("评论服务暂时无法注册设备");
        }
    }

    JSONObject danmaku(String series, String episode, long start, long duration) {
        ensureDiscussionDevice();
        return danmaku.read(series, episode, start, duration);
    }

    JSONObject comments(String series, String episode, boolean reviews, String cursor) {
        if (!reviews) {
            try {
                ensureDiscussionDevice();
                return comments.read(series, episode, cursor);
            }
            catch (Exception failure) {
                if (!cursor.isEmpty()) throw new IllegalStateException(failure);
            }
        }
        try {
            return publicComments.read(series, episode).getJSONObject(reviews ? "reviews" : "comments")
                .put("limited", true);
        } catch (JSONException invalid) {
            throw new IllegalStateException(invalid);
        }
    }

    RemoteVideo media(StreamInfo stream) { return new RemoteVideo(http, stream); }
}
