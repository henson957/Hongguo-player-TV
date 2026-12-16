package dev.local.hongguotv;

import com.hgtv.star.core.PlaybackStreams;
import com.hgtv.star.core.NoCompatibleStreamException;
import com.hgtv.star.core.StreamInfo;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Set;

/** Exercises the same resolver selection and retry state used by the TV player. */
public final class PlaybackRetryCheck {
    private static void check(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
        System.out.println("PASS "+message);
    }

    private static JSONObject variant(String codec,int quality,String url){
        return new JSONObject().put("codec_type",codec).put("quality_desc",quality+"P").put("main_url",url);
    }

    public static void main(String[] args){
        String primary="https://fixture.invalid/main-720.mp4";
        String backup="https://fixture.invalid/backup-720.mp4";
        String lower="https://fixture.invalid/lower-480.mp4";
        JSONObject model=new JSONObject().put("video_list",new JSONArray()
            .put(variant("bytevc1",720,primary).put("backup_url",backup))
            .put(variant("h264",480,lower))
            .put(variant("bytevc2",360,"https://fixture.invalid/unsupported-360.mp4")));

        PlaybackStreams streams=PlaybackStreams.INSTANCE;
        int ceiling=720;
        StreamInfo preferred=streams.select(model,ceiling);
        check(primary.equals(preferred.getUrl()),"the primary address is selected first");
        StreamInfo backupResult=streams.select(model,ceiling,Set.of(streams.fingerprint(preferred)));
        check(backup.equals(backupResult.getUrl()),"rejecting a primary address retains its declared backup");

        PlaybackAttempts attempts=new PlaybackAttempts();
        String episode="episode-5";
        String initialKey=attempts.cacheKey(episode,ceiling);
        check(attempts.recordFailure(episode,ceiling,preferred),"a primary address failure can be retried");
        check(!initialKey.equals(attempts.cacheKey(episode,ceiling)),"a same-quality retry has a fresh prefetch key");
        StreamInfo sameQuality=streams.select(model,attempts.ceiling(episode,ceiling),attempts.rejected(episode,ceiling));
        check(backup.equals(sameQuality.getUrl()),"the first retry can use a backup at the same quality");
        check(attempts.recordFailure(episode,ceiling,sameQuality),"a failed backup can be retried at a lower quality");
        StreamInfo lowerQuality=streams.select(model,attempts.ceiling(episode,ceiling),attempts.rejected(episode,ceiling));
        check(lower.equals(lowerQuality.getUrl()),"repeated failure at one quality falls back to a lower quality");
        check(attempts.rejected("episode-6",ceiling).isEmpty(),"failed addresses are scoped to their own episode");
        check(lower.equals(streams.select(model,480).getUrl()),"a manually selected quality ceiling is respected");
        try{
            streams.select(model,360);
            throw new AssertionError("Expected the 360P ceiling to exclude compatible sources");
        }catch(Exception error){
            check(error instanceof NoCompatibleStreamException && error.getMessage().contains("480P 起的候选")
                && error.getMessage().contains("上限 360P"),"an empty selection identifies the quality ceiling");
        }
        System.out.println("OFFLINE_PLAYBACK_RETRY_CHECKS_PASSED=10");
    }
}
