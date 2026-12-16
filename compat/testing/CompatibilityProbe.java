package dev.local.hongguotv.legacy;

import com.hgtv.star.core.AppCommentPages;
import com.hgtv.star.core.CatalogPage;
import com.hgtv.star.core.ContentType;
import com.hgtv.star.core.Detail;
import com.hgtv.star.core.NoCompatibleStreamException;
import com.hgtv.star.core.PlaybackQuality;
import com.hgtv.star.core.PlaybackSpeed;
import com.hgtv.star.core.PlaybackStreams;
import com.hgtv.star.core.PublicPreviewException;
import com.hgtv.star.core.RemoteVideo;
import com.hgtv.star.core.Series;
import com.hgtv.star.core.StreamInfo;
import com.hgtv.star.core.TimedComments;
import com.sun.net.httpserver.HttpServer;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.OkHttpClient;
import org.conscrypt.Conscrypt;
import org.json.JSONArray;
import org.json.JSONObject;
import okhttp3.MediaType;
import okhttp3.Protocol;
import okhttp3.Response;
import okhttp3.ResponseBody;

public final class CompatibilityProbe {
    public static void main(String[] args) throws Exception {
        Path assets = Path.of(args[1]);
        if (args[0].equals("offline")) offline(assets, Path.of(args[2]), args.length > 3 ? args[3] : "");
        else if (args[0].equals("online")) online(assets, args.length > 2 ? args[2] : "");
        else if (args[0].equals("certificates")) verifyRoots(assets, CertificateFactory.getInstance("X.509"));
        else if (args[0].equals("tls")) verifyTlsFactory(assets);
        else throw new IllegalArgumentException("Expected offline, online, certificates, or tls");
    }

    private static OkHttpClient verifyTlsFactory(Path assets) throws Exception {
        try (InputStream roots = Files.newInputStream(assets.resolve("ca-bundle.pem"))) {
            OkHttpClient http = TlsClient.create(roots);
            require(Conscrypt.isConscrypt(http.sslSocketFactory()), "HTTP uses the provider's socket factory directly");
            System.out.println("tls_factory=PASS direct provider factory");
            return http;
        }
    }

    private static void verifyRoots(Path assets, CertificateFactory certificates) throws Exception {
        KeyStore store = KeyStore.getInstance(KeyStore.getDefaultType());
        store.load(null, null);
        try (InputStream roots = Files.newInputStream(assets.resolve("ca-bundle.pem"))) {
            int installed = TlsClient.installRoots(roots, store, certificates);
            require(installed >= 100 && store.size() == installed, "bundled roots are decoded and installed");
            System.out.println("root_certificates=" + installed + " parser=" + certificates.getProvider().getName());
        }
    }

    private static void offline(Path assets, Path sample, String ffmpeg) throws Exception {
        verifySeekKeys();
        verifyPlaybackRates();
        verifyDiscussion();
        verifyPreviewAndCodecs();
        try (InputStream dictionary = Files.newInputStream(assets.resolve("pinyin.tsv"))) {
            java.util.Map<Integer, String[]> entries = PinyinTitles.read(dictionary);
            PinyinTitles pinyin = new PinyinTitles(() -> entries);
            require(pinyin.score("hg", "红果短剧") != PinyinTitles.NO_MATCH, "remote initials");
            require(pinyin.score("hongguo", "红果短剧") != PinyinTitles.NO_MATCH, "remote pinyin");
            verifySearch(pinyin);
        }
        String hevc = "{\"main_url\":\"https://example.com/hevc.mp4\",\"codec_type\":\"bytevc1\",\"quality_desc\":\"720P\"}";
        JSONObject video = new JSONObject("{\"video_list\":[" + hevc + ","
            + "{\"main_url\":\"https://example.com/avc.mp4\",\"codec_type\":\"h264\",\"quality_desc\":\"480P\"}]}");
        require(PlaybackStreams.INSTANCE.select(video, 720).getUrl().endsWith("/avc.mp4"), "compatible AVC selection");
        require(PlaybackStreams.INSTANCE.select(video, 720, Collections.emptySet(), true).getUrl().endsWith("/hevc.mp4"), "higher compatible resolution wins");
        JSONObject tie = new JSONObject(video.toString().replace("480P", "720P"));
        require(PlaybackStreams.INSTANCE.select(tie, 720, Collections.emptySet(), true).getUrl().endsWith("/avc.mp4"), "AVC preference at equal resolution");
        JSONObject onlyHevc = new JSONObject("{\"video_list\":[" + hevc + "]}");
        require(PlaybackStreams.INSTANCE.select(onlyHevc, 720, Collections.emptySet(), true).getUrl().endsWith("/hevc.mp4"), "ByteVC1-enabled fallback");
        JSONObject mixed = new JSONObject("{\"video_list\":[" + hevc + ","
            + "{\"main_url\":\"https://example.com/bytevc2.mp4\",\"codec_type\":\"bytevc2\",\"quality_desc\":\"480P\"}]}");
        expectNoCompatibleStream(mixed, 480, true);
        require(PlaybackStreams.INSTANCE.select(mixed, 720, Collections.emptySet(), true).getUrl().endsWith("/hevc.mp4"),
            "720P HEVC fallback when lower quality is ByteVC2 only");
        expectNoCompatibleStream(onlyHevc, 720, false);
        try {
            PlaybackStreams.INSTANCE.select(onlyHevc, 720, Collections.emptySet(), false);
            throw new AssertionError("Unsupported HEVC was selected");
        } catch (Exception reason) {
            require(reason instanceof NoCompatibleStreamException && reason.getMessage().contains("H.265")
                && reason.getMessage().contains("H.264"), "codec limitation explained on legacy televisions");
        }
        JSONObject resolutions = new JSONObject("{\"video_list\":["
            + "{\"main_url\":\"https://example.com/avc480.mp4\",\"codec_type\":\"h264\",\"quality_desc\":\"480P\"},"
            + "{\"main_url\":\"https://example.com/avc1080.mp4\",\"codec_type\":\"h264\",\"quality_desc\":\"1080P\"},"
            + "{\"main_url\":\"https://example.com/hevc2160.mp4\",\"codec_type\":\"bytevc1\",\"quality_desc\":\"2160P\"},"
            + "{\"main_url\":\"https://example.com/bytevc2.mp4\",\"codec_type\":\"bytevc2\",\"quality_desc\":\"2160P\"}]}");
        int auto = PlaybackQuality.INSTANCE.ceiling(PlaybackQuality.AUTO);
        require(PlaybackQuality.INSTANCE.getChoices().equals(Arrays.asList(0, 1080, 720, 480)), "automatic and manual preferences");
        require(PlaybackStreams.INSTANCE.select(resolutions, auto).getQuality().equals("1080P"), "old devices can select 1080P AVC");
        StreamInfo highest = PlaybackStreams.INSTANCE.select(resolutions, auto, Collections.emptySet(), true);
        require(highest.getQuality().equals("2160P"), "automatic selects the highest compatible resolution");
        require(PlaybackStreams.INSTANCE.select(resolutions, auto,
            Collections.singleton(PlaybackStreams.INSTANCE.fingerprint(highest)), true).getQuality().equals("1080P"), "automatic falls back after a rejected source");
        require(PlaybackStreams.INSTANCE.select(resolutions, PlaybackQuality.INSTANCE.ceiling(480), Collections.emptySet(), true)
            .getQuality().equals("480P"), "manual selection respects its ceiling");

        byte[] mp4 = Files.readAllBytes(sample);
        AtomicInteger upstreamReads = new AtomicInteger();
        HttpServer upstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        upstream.createContext("/clip.mp4", request -> {
            upstreamReads.incrementAndGet();
            String[] range = request.getRequestHeaders().getFirst("Range").substring(6).split("-");
            int start = Integer.parseInt(range[0]), end = Math.min(Integer.parseInt(range[1]), mp4.length - 1);
            request.getResponseHeaders().add("Content-Range", "bytes " + start + "-" + end + "/" + mp4.length);
            request.sendResponseHeaders(206, end - start + 1);
            try (OutputStream output = request.getResponseBody()) { output.write(mp4, start, end - start + 1); }
        });
        upstream.start();
        try {
            String source = "http://127.0.0.1:" + upstream.getAddress().getPort() + "/clip.mp4";
            verifyPreload(source, mp4, upstreamReads);
            try (RemoteVideo remote = new RemoteVideo(new OkHttpClient(), new StreamInfo(source, null, "480P"));
                 VideoPipe delivery = new VideoPipe(remote.prepare())) {
                HttpURLConnection first = (HttpURLConnection) new URL(delivery.url()).openConnection();
                first.setRequestMethod("HEAD");
                require(first.getResponseCode() == 200 && first.getContentLength() == mp4.length, "media size");
                first.disconnect();
                HttpURLConnection range = (HttpURLConnection) new URL(delivery.url()).openConnection();
                range.setRequestProperty("Range", "bytes=0-4095");
                require(range.getResponseCode() == 206, "range status");
                try (InputStream data = range.getInputStream()) {
                    require(Arrays.equals(data.readAllBytes(), Arrays.copyOf(mp4, 4096)), "range payload");
                } finally { range.disconnect(); }
                HttpURLConnection seek = (HttpURLConnection) new URL(delivery.url()).openConnection();
                seek.setRequestProperty("Range", "bytes=4096-");
                require(seek.getResponseCode() == 206, "seek status");
                try (InputStream data = seek.getInputStream()) {
                    require(Arrays.equals(data.readAllBytes(), Arrays.copyOfRange(mp4, 4096, mp4.length)), "seek payload");
                } finally { seek.disconnect(); }
                if (!ffmpeg.isEmpty()) verifyTimeSeek(ffmpeg, delivery.url());
            }
        } finally { upstream.stop(0); }
        System.out.println("PASS automatic highest compatible quality, manual ceiling, AVC/ByteVC1, pinyin, and MP4 range/seek");
    }

    private static void verifyPreload(String url, byte[] sample, AtomicInteger upstreamReads) throws Exception {
        Series series = new Series("900000", "样例", "", "", "", "");
        Detail current = new Detail(series, Arrays.asList("100001", "100002", "100003"));
        NextEpisode preload = new NextEpisode(Runnable::run, (detail, index, ceiling, scope) -> {
            require(detail == current && index == 1 && ceiling == 480, "preload resolves the exact next episode");
            return new RemoteVideo(new OkHttpClient(), new StreamInfo(url, null, "480P"));
        });
        preload.prepare(current, 1, 480);
        try (RemoteVideo warmed = preload.take(current, 1, 480)) {
            require(warmed != null, "matching next episode claims warmed video");
            int warmedReads = upstreamReads.get();
            int offset = 300 * 1024;
            require(warmedReads >= 2 && Arrays.equals(warmed.prepare().read(offset, 2048),
                Arrays.copyOfRange(sample, offset, offset + 2048)), "warm prefix extends beyond the initial MP4 header");
            require(upstreamReads.get() == warmedReads, "first playback reads reuse warmed video bytes");
        }
        require(preload.take(current, 1, 480) == null, "preload can only be claimed once");
        preload.prepare(current, 1, 480);
        require(preload.take(current, 1, 720) == null, "quality switch invalidates preloaded video");
        preload.prepare(current, 1, 480);
        preload.clear();
        require(preload.take(current, 1, 480) == null, "closing a session discards preloaded video");
        System.out.println("PASS next episode warms real MP4 bytes, reuses the prefix, and invalidates stale loads");
    }

    private static void verifyDiscussion() {
        String series = "900000", episode = "100001";
        JSONObject item = new JSONObject().put("comment_id", "c1")
            .put("common", new JSONObject().put("group_id", episode).put("status", 1)
                .put("content", new JSONObject().put("text", "示例评论")))
            .put("expand", new JSONObject().put("book_id", series).put("offset_time", 1200));
        JSONArray rows = new JSONArray().put(new JSONObject().put("comment", item))
            .put(new JSONObject().put("comment", item));
        JSONObject timed = new JSONObject().put("code", 0).put("data", new JSONObject()
            .put("extra", new JSONObject().put("next_query_danmaku_list_time", 30000)).put("data_list", rows));
        JSONArray timeline = TimedComments.Companion.parse(timed, series, episode, 0, 60000).getJSONArray("items");
        require(timeline.length() == 1 && timeline.getJSONObject(0).getLong("timeMS") == 1200, "danmaku time and deduplication");
        List<DanmakuTimeline.Item> messages = Arrays.asList(new DanmakuTimeline.Item("a", "一", 1200, 100),
            new DanmakuTimeline.Item("b", "二", 1300, 100), new DanmakuTimeline.Item("c", "三", 3000, 100));
        require(DanmakuTimeline.schedule(messages, 1, .1f, 32).size() == 2, "single-lane danmaku avoids collisions");
        require(DanmakuTimeline.schedule(messages, 2, .1f, 32).size() == 3, "two lanes show simultaneous danmaku");
        String cursor = new JSONObject().put("session_id", "probe").put("offset", 20).toString();
        JSONObject comments = new JSONObject().put("code", 0).put("data", new JSONObject()
            .put("common_list_info", new JSONObject().put("has_more", true).put("cursor", cursor).put("total", 21))
            .put("data_list", rows));
        JSONObject first = AppCommentPages.Companion.parse(comments, series, episode, "");
        require(first.getJSONArray("items").length() == 1 && cursor.equals(first.getString("nextCursor")), "comments keep the continuation cursor");
        System.out.println("PASS danmaku timing and lanes, comment pagination metadata");
    }

    private static void verifyPreviewAndCodecs() throws Exception {
        String preview = "https://hongguoduanju.com/video/public/100001/360p.mp4";
        String full = "https://example.com/full.mp4";
        JSONObject shortSource = new JSONObject().put("codec_type", "h264").put("quality_desc", "360P")
            .put("main_url", preview);
        try {
            PlaybackStreams.INSTANCE.select(shortSource);
            throw new IllegalStateException("public preview was selected for full playback");
        } catch (Exception expected) {
            require(expected instanceof PublicPreviewException, "public preview rejected with a playback limitation");
        }
        JSONObject page = new JSONObject().put("series_id", "900000").put("vid", "100001")
            .put("protectedPlayback", true);
        String html = "<script>window._ROUTER_DATA=" + new JSONObject().put("loaderData",
            new JSONObject().put("player_route", page)) + ";</script>"
            + "<script type=\"application/ld+json\">" + new JSONObject().put("@type", "VideoObject")
                .put("contentUrl", preview) + "</script>";
        try {
            PlaybackStreams.INSTANCE.web(html, "900000", "100001", 1080);
            throw new IllegalStateException("website preview was selected for full playback");
        } catch (Exception expected) {
            require(expected instanceof PublicPreviewException, "matched website preview rejected");
        }
        require(PlaybackStreams.INSTANCE.select(shortSource.put("backup_url", full)).getUrl().equals(full),
            "full AVC backup wins over public preview");
        require(DeviceDecoders.supportsHevc(KitKatCodecList.class, ProbeCodec.class), "API 16 list discovers HEVC decoding");
        require(!DeviceDecoders.supportsHevc(AvcCodecList.class, ProbeCodec.class), "HEVC encoding alone cannot enable playback");
        System.out.println("PASS short public previews are rejected and a KitKat-style decoder list can enable HEVC");
    }

    public static class AvcCodecList {
        public static int getCodecCount() { return 2; }
        public static ProbeCodec getCodecInfoAt(int index) {
            return index == 0 ? new ProbeCodec(true, "video/hevc") : new ProbeCodec(false, "video/avc");
        }
    }

    public static final class KitKatCodecList extends AvcCodecList {
        public static int getCodecCount() { return 3; }
        public static ProbeCodec getCodecInfoAt(int index) {
            return index == 2 ? new ProbeCodec(false, "video/hevc") : AvcCodecList.getCodecInfoAt(index);
        }
    }

    public static final class ProbeCodec {
        private final boolean encoder;
        private final String mime;
        ProbeCodec(boolean encoder, String mime) { this.encoder = encoder; this.mime = mime; }
        public boolean isEncoder() { return encoder; }
        public String[] getSupportedTypes() { return new String[] {mime}; }
    }

    private static void verifySearch(PinyinTitles pinyin) {
        JSONObject show = new JSONObject().put("series_id", "900000").put("series_title", "少夫人来自东北");
        JSONObject suggestion = new JSONObject().put("name", "少夫人来自东北").put("video_data", show);
        AtomicInteger catalogRequests = new AtomicInteger();
        OkHttpClient simulated = new OkHttpClient.Builder().addInterceptor(chain -> {
            String path = chain.request().url().encodedPath();
            String query = chain.request().url().queryParameter("query");
            String body = "unavailable";
            int code = 503;
            if (path.equals("/incent_resource/suggestion") && !"sfrlzdb".equals(query)) {
                body = new JSONObject().put("suggest_list", new JSONArray().put(suggestion).put(suggestion)).toString();
                code = 200;
            } else if (path.startsWith("/category/real-drama")) {
                catalogRequests.incrementAndGet();
                JSONObject section = new JSONObject().put("recommendList", new JSONArray().put(show))
                    .put("pagination", new JSONObject().put("totalPages", 3));
                body = "<script>window._ROUTER_DATA=" + new JSONObject().put("loaderData",
                    new JSONObject().put("category_$", section)) + ";</script>";
                code = 200;
            }
            return new Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code)
                .message("test").body(ResponseBody.create(MediaType.parse("text/plain; charset=utf-8"), body)).build();
        }).build();
        CatalogClient client = new CatalogClient(simulated, false);
        for (String keyword : Arrays.asList("少夫人", "shaofuren", "sfrlzdb")) {
            CatalogPage page = client.search(keyword, 1, pinyin, Collections.emptyList());
            require(page.getItems().size() == 1 && "900000".equals(page.getItems().get(0).getId()),
                "search resolves and deduplicates " + keyword);
        }
        require(catalogRequests.get() == 1, "search uses catalog fallback when suggestions and ranking fail");
        System.out.println("PASS Chinese title search, full pinyin, initials, and catalog fallback");
    }

    private static void verifySeekKeys() {
        int left = PlaybackSeek.keyDelta(21, false), right = PlaybackSeek.keyDelta(22, false);
        require(left == -10000 && right == 10000, "picture-focused arrows seek in 10-second steps");
        require(PlaybackSeek.keyDelta(21, true) == 0 && PlaybackSeek.keyDelta(22, true) == 0,
            "focused controls keep arrow navigation");
        PlaybackSeek seek = new PlaybackSeek();
        require(seek.moveBy(right, 20000, 90000) == 30000, "first right key submits a seek");
        require(seek.moveBy(right, 20000, 90000) == PlaybackSeek.NONE && seek.position(20000) == 40000,
            "second right key accumulates while the first seek is pending");
        require(seek.moveBy(left, 20000, 90000) == PlaybackSeek.NONE && seek.position(20000) == 30000,
            "left key adjusts the pending target in the opposite direction");
        require(seek.moveBy(right, 20000, 90000) == PlaybackSeek.NONE && seek.complete() == 40000,
            "completed native seek submits the latest accumulated target");
        require(seek.complete() == PlaybackSeek.NONE && seek.position(40001) == 40001,
            "completed seek returns to the player position");
        require(seek.moveBy(left, 4000, 90000) == 0 && seek.complete() == PlaybackSeek.NONE,
            "rewind clamps at the start");
        require(seek.moveBy(right, 86000, 90000) == 89700 && seek.complete() == PlaybackSeek.NONE,
            "fast-forward clamps near the end");
        System.out.println("PASS remote key routing and rapid right/right/left/right while seeking");
    }

    private static void verifyPlaybackRates() {
        List<Float> expected = Arrays.asList(.75f, 1f, 1.25f, 1.5f, 2f, 3f);
        require(PlaybackSpeed.INSTANCE.getTelevisionOptions().equals(expected), "2.0.5 playback speed options");
        require(NativePlaybackRate.discover(ProbePlayer.class, 10) == null, "API 10 stays at normal speed");
        require(NativePlaybackRate.discover(ProbePlayer.class, 22) == null, "API 22 has no playback parameters");
        NativePlaybackRate rate = NativePlaybackRate.discover(ProbePlayer.class, 28);
        require(rate != null, "API 28 can use playback parameters");
        ProbePlayer player = new ProbePlayer();
        for (float value : expected) require(rate.apply(player, value) && player.speed == value, "applies " + value);
        require(!rate.apply(player, 4f) && player.speed == 3f, "rejected rate preserves the previous value");
        System.out.println("PASS 2.0.5 speed presets, API 10 gating, parameter application and error handling (mock player)");
    }

    public static final class ProbePlayer {
        float speed = 1f;
        public ProbeParameters getPlaybackParams() { return new ProbeParameters(speed); }
        public void setPlaybackParams(ProbeParameters args) {
            if (args.speed > 3f) throw new IllegalArgumentException("rate not supported");
            speed = args.speed;
        }
    }

    public static final class ProbeParameters {
        float speed;
        ProbeParameters(float speed) { this.speed = speed; }
        public ProbeParameters setSpeed(float value) { speed = value; return this; }
    }

    private static void expectNoCompatibleStream(JSONObject model, int quality, boolean hevc) {
        try {
            PlaybackStreams.INSTANCE.select(model, quality, Collections.emptySet(), hevc);
            throw new IllegalStateException("unexpected compatible stream");
        } catch (Exception rejected) {
            require(rejected instanceof NoCompatibleStreamException, "incompatible stream was rejected");
        }
    }

    private static void online(Path assets, String ffmpeg) throws Exception {
        CertificateFactory conscrypt = CertificateFactory.getInstance("X.509", Conscrypt.newProvider());
        try (InputStream roots = Files.newInputStream(assets.resolve("ca-bundle.pem"))) {
            System.out.println("legacy_bulk_root_count=" + conscrypt.generateCertificates(roots).size());
        } catch (java.security.cert.CertificateException rejected) {
            System.out.println("legacy_bulk_parser_rejected_bundle");
        }
        verifyRoots(assets, conscrypt);
        CatalogClient client = new CatalogClient(verifyTlsFactory(assets), true);
        List<Series> shows;
        try {
            shows = client.home(1).getItems();
            System.out.println("rank_count=" + shows.size());
        } catch (Exception failure) {
            System.out.println("rank_failed=" + clean(failure));
            shows = Collections.emptyList();
        }
        try {
            List<Series> catalog = client.catalog(ContentType.SHORT, 1).getItems();
            System.out.println("catalog_count=" + catalog.size());
            if (shows.isEmpty()) shows = catalog;
        } catch (Exception failure) {
            System.out.println("catalog_failed=" + clean(failure));
        }
        verifyLiveSearch(client, assets);
        int passed = 0;
        int laterHevc = 0;
        int preloaded = 0;
        int showsWithLaterEpisodes = 0;
        boolean decoded = false;
        int auto = PlaybackQuality.INSTANCE.ceiling(PlaybackQuality.AUTO);
        for (Series series : shows.subList(0, Math.min(shows.size(), 3))) {
            int playable = 0;
            Detail detail = null;
            try {
                detail = client.detail(series);
                System.out.println("series=" + series.getTitle() + " episodes=" + detail.getEpisodes().size());
                for (int index = 0; index < Math.min(3, detail.getEpisodes().size()); index++) {
                    StreamInfo stream;
                    try { stream = client.stream(detail, index, auto, Collections.emptySet()); }
                    catch (Exception unavailable) { stream = client.stream(detail, index, 720, Collections.emptySet()); }
                    try (RemoteVideo remote = client.media(stream)) {
                        remote.prepare();
                        byte[] input = remote.read(0, 65536);
                        byte[] next = remote.read(Math.min(1048576, remote.getTotal() / 2), 4096);
                        require(input.length > 8 && new String(input, 4, 4, StandardCharsets.US_ASCII).equals("ftyp"), "valid MP4 start");
                        require(next.length > 0, "valid subsequent range");
                        String header = new String(input, StandardCharsets.ISO_8859_1);
                        int avc = header.indexOf("avcC");
                        String codec = avc >= 0 ? "AVC" : header.contains("hvcC") ? "HEVC" : "unknown";
                        int profile = avc >= 0 && avc + 5 < input.length ? input[avc + 5] & 255 : 0;
                        System.out.println("episode=" + (index + 1) + " quality=" + stream.getQuality() + " codec=" + codec + " profile=" + profile
                            + " first_bytes=" + input.length + " seek_bytes=" + next.length + " total_bytes=" + remote.getTotal());
                        if (codec.equals("AVC") || codec.equals("HEVC")) { playable++; passed++; }
                        if (index > 0 && codec.equals("HEVC")) {
                            laterHevc++;
                            if (!decoded && !ffmpeg.isEmpty()) {
                                decode(ffmpeg, remote);
                                decoded = true;
                            }
                        }
                    }
                    if (index == 0 && detail.getEpisodes().size() > 1 && probePreload(client, detail, auto)) preloaded++;
                }
            } catch (Exception failure) {
                System.out.println("source_failed=" + clean(failure) + " trace=" + client.resolver.getLastTrace());
            }
            if (detail != null && !detail.getEpisodes().isEmpty()) probeDiscussion(client, detail);
            if (playable >= 2 && ++showsWithLaterEpisodes == 2) break;
        }
        require(passed > 0, "no compatible real MP4 source verified");
        require(laterHevc > 0, "no later ByteVC1 episode verified");
        require(preloaded > 0, "no live next-episode video bytes preloaded");
        if (!ffmpeg.isEmpty()) require(decoded, "real HEVC video and audio decoded");
        verifyLegacySource(new CatalogClient(client.http, false), shows.get(0), auto, ffmpeg);
    }

    private static void verifyLiveSearch(CatalogClient client, Path assets) throws Exception {
        java.util.Map<Integer, String[]> dictionary = PinyinTitles.read(Files.newInputStream(assets.resolve("pinyin.tsv")));
        PinyinTitles pinyin = new PinyinTitles(() -> dictionary);
        for (String word : Arrays.asList("少夫人来自东北", "shaofuren", "sfrlzdb")) {
            CatalogPage result = client.search(word, 1, pinyin, Collections.emptyList());
            require(result.getItems().stream().anyMatch(item -> item.getTitle().contains("少夫人来自东北")),
                "live search finds the series for " + word);
            System.out.println("search=" + word + " matches=" + result.getItems().size());
        }
    }

    private static void verifyLegacySource(CatalogClient client, Series series, int ceiling, String ffmpeg) throws Exception {
        Detail detail = client.detail(series);
        for (int index = 0; index < Math.min(2, detail.getEpisodes().size()); index++) {
            try {
                StreamInfo source = client.stream(detail, index, ceiling, Collections.emptySet());
                require(!source.getUrl().contains("/video/public/"), "legacy player must not receive the short preview");
                if (!ffmpeg.isEmpty()) {
                    try (RemoteVideo video = client.media(source); VideoPipe pipe = new VideoPipe(video.prepare())) {
                        frameAt(ffmpeg, pipe.url(), "25");
                    }
                }
                System.out.println("avc_only_episode=" + (index + 1) + " quality=" + source.getQuality());
            } catch (NoCompatibleStreamException unavailable) {
                System.out.println("avc_only_episode=" + (index + 1) + " " + clean(unavailable));
            }
        }
    }

    private static void probeDiscussion(CatalogClient client, Detail detail) {
        String series = detail.getSeries().getId();
        String episode = detail.getEpisodes().get(0);
        try {
            JSONObject result = client.danmaku(series, episode, 0, 120000);
            System.out.println("danmaku_count=" + result.getJSONArray("items").length() + " next_ms=" + result.getLong("nextMS"));
        } catch (Exception failure) { System.out.println("danmaku_failed=" + clean(failure)); }
        for (boolean reviews : new boolean[] {false, true}) {
            String label = reviews ? "series_reviews" : "episode_comments";
            try {
                JSONObject result = client.comments(series, episode, reviews, "");
                System.out.println(label + "_count=" + result.getJSONArray("items").length()
                    + " preview=" + result.optBoolean("limited"));
                if (result.optBoolean("hasMore")) {
                    JSONObject second = client.comments(series, episode, reviews, result.getString("nextCursor"));
                    System.out.println(label + "_page2_count=" + second.getJSONArray("items").length());
                }
            } catch (Exception failure) { System.out.println(label + "_failed=" + clean(failure)); }
        }
    }

    private static boolean probePreload(CatalogClient client, Detail detail, int ceiling) {
        NextEpisode preload = new NextEpisode(Runnable::run, (target, index, max, scope) ->
            client.media(scope.run(() -> client.preloadStream(target, index, max))));
        preload.prepare(detail, 1, ceiling);
        try (RemoteVideo warmed = preload.take(detail, 1, ceiling)) {
            if (warmed == null) {
                System.out.println("preload_failed=true trace=" + client.resolver.getLastTrace());
                return false;
            }
            int bytes = (int) Math.min(1024 * 1024, warmed.getTotal());
            int loaded = warmed.read(0, bytes).length;
            System.out.println("preload_episode=2 bytes=" + loaded + " quality=" + warmed.getInfo().getQuality());
            return loaded > 0;
        } catch (Exception failure) {
            System.out.println("preload_failed=" + clean(failure));
            return false;
        }
    }

    private static void decode(String ffmpeg, RemoteVideo remote) throws Exception {
        try (VideoPipe pipe = new VideoPipe(remote)) {
            Process decoder = new ProcessBuilder(ffmpeg, "-nostdin", "-v", "error", "-xerror", "-i", pipe.url(),
                "-map", "0:v:0", "-map", "0:a:0", "-t", "3", "-f", "null", "-").inheritIO().start();
            if (!decoder.waitFor(30, TimeUnit.SECONDS)) {
                decoder.destroyForcibly();
                throw new IllegalStateException("HEVC decode timed out");
            }
            require(decoder.exitValue() == 0, "HEVC and audio decode through the same delivery path");
            System.out.println("decode=PASS HEVC video and audio through loopback delivery");
            verifyTimeSeek(ffmpeg, pipe.url());
            frameAt(ffmpeg, pipe.url(), "25");
            System.out.println("full_episode_frame=PASS at 00:25");
        }
    }

    private static void verifyTimeSeek(String ffmpeg, String url) throws Exception {
        String forward = frameAt(ffmpeg, url, "12");
        String backward = frameAt(ffmpeg, url, "2");
        require(!forward.equals(backward), "forward and backward seeks decode different frames");
        System.out.println("seek_decode=PASS 00:12 then 00:02 through loopback delivery");
    }

    private static String frameAt(String ffmpeg, String url, String seconds) throws Exception {
        Process decoder = new ProcessBuilder(ffmpeg, "-nostdin", "-v", "error", "-xerror", "-ss", seconds,
            "-i", url, "-map", "0:v:0", "-an", "-frames:v", "1", "-f", "framemd5", "-")
            .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        if (!decoder.waitFor(30, TimeUnit.SECONDS)) {
            decoder.destroyForcibly();
            throw new IllegalStateException("seek timed out at " + seconds + " seconds");
        }
        require(decoder.exitValue() == 0, "video decode after seeking to " + seconds + " seconds");
        try (InputStream output = decoder.getInputStream()) {
            return new String(output.readAllBytes(), StandardCharsets.US_ASCII).lines()
                .filter(line -> !line.startsWith("#") && line.contains(","))
                .map(line -> line.substring(line.lastIndexOf(',') + 1).trim())
                .findFirst().orElseThrow(() -> new IllegalStateException("no frame after seeking to " + seconds + " seconds"));
        }
    }

    private static String clean(Exception failure) {
        String message = failure.getMessage();
        return failure.getClass().getSimpleName() + (message == null || message.contains("://") ? "" : " " + message);
    }

    private static void require(boolean condition, String label) {
        if (!condition) throw new IllegalStateException(label);
    }
}
