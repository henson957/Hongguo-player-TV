// SPDX-License-Identifier: GPL-3.0-only
package dev.local.hongguotv.legacy;

import com.hgtv.star.core.Detail;
import com.hgtv.star.core.RemoteVideo;
import com.hgtv.star.core.RequestScope;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

final class NextEpisode {
    interface Source {
        RemoteVideo open(Detail detail, int index, int ceiling, RequestScope scope) throws Exception;
    }

    private static final long FRESHNESS = TimeUnit.MINUTES.toNanos(2);
    private final Executor worker;
    private final Source source;
    private Job job;

    NextEpisode(Executor worker, Source source) {
        this.worker = worker;
        this.source = source;
    }

    synchronized void prepare(Detail detail, int index, int ceiling) {
        clear();
        if (index >= detail.getEpisodes().size()) return;
        Job next = new Job(detail, index, ceiling);
        job = next;
        worker.execute(() -> warm(next));
    }

    private void warm(Job next) {
        RemoteVideo video = null;
        try {
            video = source.open(next.detail, next.index, next.ceiling, next.scope);
            final RemoteVideo candidate = video;
            next.scope.run(() -> candidate.warm());
            synchronized (this) {
                if (job == next) {
                    next.video = candidate;
                    next.readyAt = System.nanoTime();
                    video = null;
                }
            }
        } catch (Exception | LinkageError unavailable) {
            // A normal episode load can retry with the foreground resolver.
        } finally {
            if (video != null) video.close();
        }
    }

    synchronized RemoteVideo take(Detail detail, int index, int ceiling) {
        RemoteVideo result = null;
        if (job != null && job.detail == detail && job.index == index && job.ceiling == ceiling
            && job.video != null && System.nanoTime() - job.readyAt < FRESHNESS) {
            result = job.video;
            job.video = null;
        }
        clear();
        return result;
    }

    synchronized void clear() {
        if (job == null) return;
        job.scope.cancel();
        if (job.video != null) job.video.close();
        job = null;
    }

    private static final class Job {
        final Detail detail;
        final int index;
        final int ceiling;
        final RequestScope scope = new RequestScope();
        RemoteVideo video;
        long readyAt;

        Job(Detail detail, int index, int ceiling) {
            this.detail = detail;
            this.index = index;
            this.ceiling = ceiling;
        }
    }
}
