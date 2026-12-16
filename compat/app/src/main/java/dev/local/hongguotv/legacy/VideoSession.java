// SPDX-License-Identifier: GPL-3.0-only
package dev.local.hongguotv.legacy;

import android.media.MediaPlayer;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import com.hgtv.star.core.ContentRepository;
import com.hgtv.star.core.Detail;
import com.hgtv.star.core.BatchPlaybackResolver;
import com.hgtv.star.core.NoCompatibleStreamException;
import com.hgtv.star.core.PlaybackQuality;
import com.hgtv.star.core.PlaybackStreams;
import com.hgtv.star.core.RemoteVideo;
import com.hgtv.star.core.RequestScope;
import com.hgtv.star.core.StreamInfo;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;

final class VideoSession implements SurfaceHolder.Callback {
    private static final int MAX_STREAM_ATTEMPTS = 12;
    private static final Method PRECISE_SEEK = preciseSeekMethod();
    private static final int SEEK_CLOSEST = 3;
    private static final NativePlaybackRate PLAYBACK_RATE = NativePlaybackRate.discover(MediaPlayer.class, Build.VERSION.SDK_INT);

    interface Events {
        void status(String message);
        void ready(int width, int height);
        void complete();
        void failed(Throwable error);
        void speedChanged(float speed);
    }

    private final TvApp app;
    private final Events events;
    private final Handler main = new Handler();
    private final SurfaceHolder holder;
    private final NextEpisode next;
    private final DanmakuOverlay danmaku;
    private boolean available;
    private boolean prepared;
    private boolean closed;
    private boolean paused;
    private int generation;
    private int qualityCeiling;
    private int preferredCeiling;
    private int episodeRevision;
    private int episode;
    private int resumePosition;
    private int attempts;
    private int failedQuality;
    private int failuresAtQuality;
    private String playingQuality = "";
    private float playbackSpeed = 1f;
    private Detail detail;
    private volatile RequestScope request;
    private RemoteVideo inPreparation;
    private VideoPipe pipe;
    private MediaPlayer player;
    private final Set<String> failed = new HashSet<String>();
    private final PlaybackSeek seek = new PlaybackSeek();

    VideoSession(TvApp app, SurfaceView surface, DanmakuOverlay danmaku, Events events) {
        this.app = app;
        this.events = events;
        this.danmaku = danmaku;
        next = new NextEpisode(app.preload, (target, index, ceiling, scope) -> {
            CatalogClient client = app.client();
            return client.media(scope.run(() -> client.preloadStream(target, index, ceiling)));
        });
        holder = surface.getHolder();
        holder.setType(SurfaceHolder.SURFACE_TYPE_PUSH_BUFFERS);
        holder.addCallback(this);
        available = holder.getSurface().isValid();
    }

    void load(Detail detail, int episode, int position, int quality) {
        int ceiling = PlaybackQuality.INSTANCE.ceiling(quality);
        RemoteVideo warmed = available ? next.take(detail, episode, ceiling) : null;
        resetRequest();
        episodeRevision++;
        failed.clear();
        attempts = 0;
        failedQuality = 0;
        failuresAtQuality = 0;
        paused = false;
        this.detail = detail;
        this.episode = episode;
        this.resumePosition = position;
        preferredCeiling = qualityCeiling = ceiling;
        if (available) open(warmed);
    }

    private void open() { open(null); }

    private void open(RemoteVideo warmed) {
        if (detail == null || closed) return;
        final int ticket = ++generation;
        final int attempt = attempts++;
        events.status(warmed != null ? "正在打开已预加载视频…" :
            attempt == 0 ? "正在取播放地址…" : "正在尝试备用片源…");
        final int max = qualityCeiling;
        final Detail target = detail;
        final int targetEpisode = episode;
        final Set<String> excluded = new HashSet<String>(failed);
        final RequestScope scope = new RequestScope();
        request = scope;
        synchronized (this) { inPreparation = warmed; }
        app.content.execute(() -> {
            try {
                RemoteVideo remote = warmed;
                if (remote == null) {
                    CatalogClient client = app.client();
                    StreamInfo stream = scope.run(() -> client.stream(target, targetEpisode, max, excluded));
                    remote = client.media(stream);
                }
                final RemoteVideo media = remote;
                StreamInfo stream = remote.getInfo();
                synchronized (this) {
                    if (scope != request) { remote.close(); return; }
                    inPreparation = remote;
                }
                try {
                    VideoPipe source = new VideoPipe(remote.prepare());
                    main.post(() -> {
                        synchronized (VideoSession.this) {
                            if (inPreparation == media) inPreparation = null;
                        }
                        if (closed || ticket != generation || !available) { source.close(); return; }
                        pipe = source;
                        startPlayer(source.url(), stream);
                    });
                } catch (Exception error) {
                    remote.close();
                    main.post(() -> failure(ticket, stream, error));
                }
            } catch (Exception error) {
                main.post(() -> failure(ticket, null, error));
            } catch (LinkageError unavailable) {
                main.post(() -> failure(ticket, null, unavailable));
            }
        });
    }

    private void startPlayer(String address, StreamInfo stream) {
        final int ticket = generation;
        try {
            MediaPlayer candidate = new MediaPlayer();
            player = candidate;
            candidate.setAudioStreamType(AudioManager.STREAM_MUSIC);
            candidate.setDisplay(holder);
            candidate.setDataSource(address);
            candidate.setOnPreparedListener(ready -> {
                if (ready != player) return;
                prepared = true;
                playingQuality = "自动".equals(stream.getQuality()) ? "" : stream.getQuality();
                if (resumePosition > 0) seekTo(ready, seek.moveTo(resumePosition, 0, ready.getDuration()));
                if (!paused) {
                    ready.start();
                    applyPreferredSpeed();
                } else events.speedChanged(speed());
                events.status("");
                events.ready(ready.getVideoWidth(), ready.getVideoHeight());
                danmaku.showEpisode(this, detail.getSeries().getId(), detail.getEpisodes().get(episode));
                next.prepare(detail, episode + 1, preferredCeiling);
            });
            candidate.setOnVideoSizeChangedListener((ready, width, height) -> {
                if (ready == player) events.ready(width, height);
            });
            candidate.setOnSeekCompleteListener(ready -> {
                if (ready == player) {
                    seekTo(ready, seek.complete());
                    danmaku.invalidate();
                }
            });
            candidate.setOnCompletionListener(ready -> {
                if (ready != player) return;
                paused = true;
                events.complete();
            });
            candidate.setOnErrorListener((broken, what, extra) -> {
                if (broken == player) {
                    resumePosition = position();
                    failure(ticket, stream, new IllegalStateException("设备解码失败（" + what + ", " + extra + "）"));
                }
                return true;
            });
            candidate.prepareAsync();
        } catch (Exception error) {
            failure(ticket, stream, error);
        }
    }

    private void failure(int ticket, StreamInfo stream, Throwable error) {
        if (ticket != generation || closed) return;
        if (stream != null) {
            failed.add(PlaybackStreams.INSTANCE.fingerprint(stream));
            int actual = ContentRepository.Companion.qualityNumber(stream.getQuality());
            if (actual > 0) {
                failuresAtQuality = actual == failedQuality ? failuresAtQuality + 1 : 1;
                failedQuality = actual;
                // Allow a second source at the same resolution before lowering the ceiling.
                if (failuresAtQuality >= 2) qualityCeiling = Math.min(qualityCeiling, actual - 1);
            }
        }
        resetRequest();
        if (available && !(error instanceof NoCompatibleStreamException || error instanceof BatchPlaybackResolver.RateLimited)
            && attempts < (stream == null ? 3 : MAX_STREAM_ATTEMPTS) && qualityCeiling > 0) { open(); return; }
        events.failed(error);
    }

    String playingQuality() { return playingQuality; }

    static boolean supportsSpeed() { return PLAYBACK_RATE != null; }

    float speed() { return !supportsSpeed() ? 1f : prepared && !paused ? playbackSpeed : app.speed(); }

    boolean setSpeed(float rate) {
        if (!supportsSpeed()) return false;
        // Setting MediaPlayer's speed can start a paused player. Apply it when playback resumes.
        if (prepared && !paused && player != null && !applySpeed(rate)) return false;
        app.speed(rate);
        events.speedChanged(speed());
        return true;
    }

    private void applyPreferredSpeed() {
        if (supportsSpeed()) applySpeed(app.speed());
        events.speedChanged(speed());
    }

    private boolean applySpeed(float rate) {
        if (playbackSpeed == rate) return true;
        if (!PLAYBACK_RATE.apply(player, rate)) return false;
        playbackSpeed = rate;
        return true;
    }

    boolean toggle() {
        if (!prepared || player == null) return false;
        if (!paused) { player.pause(); paused = true; danmaku.invalidate(); return false; }
        player.start();
        paused = false;
        applyPreferredSpeed();
        danmaku.invalidate();
        return true;
    }

    void seekBy(int delta) {
        if (prepared && player != null) {
            seekTo(player, seek.moveBy(delta, position(), duration()));
        }
    }

    private static Method preciseSeekMethod() {
        if (Build.VERSION.SDK_INT < 26) return null;
        try { return MediaPlayer.class.getMethod("seekTo", long.class, int.class); }
        catch (Exception unavailable) { return null; }
    }

    private void seekTo(MediaPlayer target, int position) {
        if (position == PlaybackSeek.NONE) return;
        if (PRECISE_SEEK != null) {
            try {
                PRECISE_SEEK.invoke(target, (long) position, SEEK_CLOSEST);
                return;
            } catch (Exception unavailable) {
                // Some vendor players only implement the original MediaPlayer seek call.
            }
        }
        try { target.seekTo(position); }
        catch (IllegalStateException unavailable) { seek.clear(); }
    }

    int position() {
        try { return seek.position(prepared && player != null ? player.getCurrentPosition() : resumePosition); }
        catch (IllegalStateException invalid) { return resumePosition; }
    }

    int duration() {
        try { return prepared && player != null ? player.getDuration() : 0; }
        catch (IllegalStateException invalid) { return 0; }
    }

    boolean started() { return prepared; }

    boolean playing() { return prepared && !paused; }

    String seriesId() { return detail == null ? null : detail.getSeries().getId(); }

    String episodeId() { return detail == null ? null : detail.getEpisodes().get(episode); }

    int pauseForComments() {
        if (paused) return -1;
        paused = true;
        if (prepared && player != null) player.pause();
        danmaku.invalidate();
        return episodeRevision;
    }

    void resumeAfterComments(int revision) {
        if (closed || !paused || revision != episodeRevision || revision < 0) return;
        if (prepared) toggle();
        else paused = false;
    }

    void clear() {
        episodeRevision++;
        detail = null;
        resetRequest();
    }

    private void resetRequest() {
        generation++;
        danmaku.clear();
        next.clear();
        prepared = false;
        playingQuality = "";
        playbackSpeed = 1f;
        seek.clear();
        synchronized (this) {
            if (request != null) request.cancel();
            request = null;
            if (inPreparation != null) inPreparation.close();
            inPreparation = null;
        }
        if (player != null) { player.release(); player = null; }
        if (pipe != null) { pipe.close(); pipe = null; }
    }

    void close() {
        closed = true;
        holder.removeCallback(this);
        resetRequest();
    }

    @Override public void surfaceCreated(SurfaceHolder created) { if (!available) { available = true; open(); } }
    @Override public void surfaceChanged(SurfaceHolder changed, int format, int width, int height) { }
    @Override public void surfaceDestroyed(SurfaceHolder destroyed) {
        resumePosition = position();
        available = false;
        resetRequest();
    }
}
