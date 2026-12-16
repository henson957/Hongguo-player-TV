// SPDX-License-Identifier: GPL-3.0-only
import com.hgtv.star.core.*;
import okhttp3.*;
import org.json.*;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.atomic.*;
import kotlin.jvm.functions.Function0;

/** Synthetic HTTP responses only. The interceptor must never call proceed. */
public class ResilienceCheck {
    private static int checks;
    private static void check(boolean ok,String name){
        if(!ok)throw new AssertionError(name);
        System.out.println("PASS "+name);
        checks++;
    }
    private static void mustFail(Runnable work,String message){
        try{work.run();throw new AssertionError(message);}catch(Exception e){check(true,message);}
    }
    private static JSONObject row(String path){
        return new JSONObject().put("codec_type","h264").put("play_url","https://media.invalid/"+path);
    }
    private static void streams(){
        var streams=PlaybackStreams.INSTANCE;
        JSONObject array=new JSONObject().put("video_list",new JSONArray().put(row("first")).put(row("second")));
        StreamInfo first=streams.select(array,720);
        check(first.getUrl().endsWith("/first")&&first.getQuality().equals("自动"),"play_url accepted and array index never becomes quality");
        check(streams.select(array,720,Set.of(streams.fingerprint(first))).getUrl().endsWith("/second"),"secondary URL remains available after first failure");
        var sized=row("portrait").put("video_meta",new JSONObject().put("width",540).put("height",960));
        check(streams.select(new JSONObject().put("video_list",new JSONObject().put("video_0",sized)),720).getQuality().equals("540P"),"nested portrait dimensions use short side");
        var keyed=new JSONObject().put("video_list",new JSONObject().put("720p",row("HD")).put("1",row("unknown")));
        check(streams.select(keyed,720).getQuality().equals("720P")&&streams.select(keyed,480).getQuality().equals("自动"),"numeric position does not beat a known resolution or force 1P");
    }
    private static void routes()throws Exception{
        AtomicLong now=new AtomicLong(1800000000000L);
        AtomicInteger mode=new AtomicInteger(0);
        List<String> hits=new ArrayList<>();
        OkHttpClient client=new OkHttpClient.Builder().addInterceptor(chain->{
            Request req=chain.request();
            String host=req.url().host().split("[.]")[0];
            String line=host.substring(host.length()-1);
            boolean batch=req.url().encodedPath().contains("multi_video_model");
            if(req.body()==null || !host.startsWith("api5-normal-sinfonline"))throw new AssertionError("unexpected fallback");
            okio.Buffer input=new okio.Buffer();req.body().writeTo(input);
            JSONObject payload=new JSONObject(input.readUtf8());
            String route=batch?"batch":payload.getJSONObject("biz_param").getInt("video_platform")==3?"compat":"single";
            hits.add(line+"-"+route);
            if(batch && !"player".equals(payload.optString("dr_scene")))throw new AssertionError("missing player scene");
            if(mode.get()==0 && line.equals("b"))throw new java.net.SocketTimeoutException("fixture");
            String id=batch?payload.getJSONObject("mixed_video_id_map").getJSONArray("1004").getString(0):payload.getString("video_id");
            int code=mode.get()==2?429:mode.get()==3?403:mode.get()==4&&line.equals("b")?503:200;
            var video=row(id).put("backup_url","https://media.invalid/backup"+id).put("quality_desc","720P");
            var model=new JSONObject().put("video_list",new JSONArray().put(video));
            var entry=new JSONObject().put("video_model",model.toString());
            if(mode.get()==5 && batch)entry.put("video_id","999999");
            String body=new JSONObject().put("code",0).put("data",new JSONObject().put(id,entry)).toString();
            return new Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(code).message("fixture")
                .header("Retry-After","15").body(ResponseBody.create(body,null)).build();
        }).build();
        try{
            ContentRepository repo=new ContentRepository(client,now::get);
            repo.setDeviceIdentity(Map.of("device_id","123456789012345678","iid","223456789012345678"));
            var resolver=new BatchPlaybackResolver(repo,now::get);
            var stream=resolver.resolve("100","200",List.of(),720,false);
            check(hits.equals(List.of("b-batch","a-compat")),"timed-out host is skipped without retrying four paths or registering");
            hits.clear();
            resolver.resolve("101","201",List.of(),720,true);
            check(hits.equals(List.of("a-compat")),"preload remembers the working host and model route across series");
            mode.set(1);hits.clear();now.addAndGet(31000);
            resolver.resolve("101","202",List.of(),720,false);
            check(hits.equals(List.of("a-batch")),"batch is retried on the healthy host after 30 seconds");
            hits.clear();now.addAndGet(121000);
            resolver.resolve("101","203",List.of(),720,false);
            check(hits.equals(List.of("b-batch")),"host preference expires");
            mode.set(2);hits.clear();
            mustFail(()->resolver.resolve("101","204",List.of(),720,true),"429 terminates prefetch");
            mode.set(1);now.addAndGet(14999);
            mustFail(()->resolver.resolve("101","205",List.of(),720,false),"Retry-After also covers a foreground cache miss");
            check(resolver.resolve("100","200",List.of(),720,false,Set.of(PlaybackStreams.INSTANCE.fingerprint(stream)))
                .getUrl().endsWith("backup200")&&hits.size()==1,"already cached backup still works during throttling without a request");
            now.incrementAndGet();
            resolver.resolve("101","205",List.of(),720,false);
            check(hits.size()==2,"normal playback resumes at cooldown expiry");
            hits.clear();mode.set(3);
            mustFail(()->resolver.resolve("101","206",List.of(),720,false),"access denial is surfaced");
            check(hits.size()==1,"access denial does not trigger alternate credentials or endpoints");
            mode.set(4);hits.clear();
            resolver.resolve("101","207",List.of(),720,false);
            check(hits.equals(List.of("b-batch","a-compat")),"gateway outage moves to another host");
            resolver.clear();hits.clear();mode.set(5);
            resolver.resolve("101","207",List.of(),720,false);
            check(hits.equals(List.of("b-batch","b-single")),"session reset clears route and model and conflicting video ID is discarded");
        }finally{client.connectionPool().evictAll();client.dispatcher().executorService().shutdownNow();}
    }
    private static void appDetails()throws Exception{
        AtomicLong now=new AtomicLong(1800000000000L);
        List<String> calls=new ArrayList<>();
        JSONObject web=new JSONObject().put("series_id","100").put("episode_cnt",2).put("vid_list",new JSONArray(List.of("202")));
        String html="<script>window._ROUTER_DATA="+new JSONObject().put("loaderData",new JSONObject()
            .put("detail_page",new JSONObject().put("seriesDetail",web)))+";</script>";
        var rows=new JSONArray().put(new JSONObject().put("vid_index",2).put("vid","202"))
            .put(new JSONObject().put("vid_index",1).put("vid","201"));
        JSONObject detail=new JSONObject().put("series_id_str","100").put("series_title","离线样例").put("episode_cnt",2)
            .put("content_type",1).put("video_platform",3).put("video_list",rows);
        OkHttpClient client=new OkHttpClient.Builder().addInterceptor(chain->{
            Request req=chain.request();
            String path=req.url().encodedPath();
            String data;
            if(path.equals("/detail")){
                calls.add("web");data=html;
            }else if(path.equals("/novel/player/video_detail/v1/")){
                if(req.url().host().startsWith("api5-normal-sinfonlineb.")){
                    calls.add("detail-b");throw new java.net.ConnectException("offline fixture");
                }
                calls.add("detail-a");
                data=new JSONObject().put("code",0).put("data",new JSONObject().put("video_data",detail)).toString();
            }else if(path.equals("/novel/player/multi_video_model/v1/")){
                calls.add("batch");
                if(!"gzip".equals(req.header("Content-Encoding")))throw new AssertionError("typed model encoding");
                var buf=new okio.Buffer();req.body().writeTo(buf);
                try(var in=new java.util.zip.GZIPInputStream(buf.inputStream())){
                    var json=new JSONObject(new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
                    if(!json.getJSONObject("mixed_video_id_map").getJSONArray("1").getString(0).matches("201|202"))
                        throw new AssertionError("content type or episode not preserved");
                }
                data="";
            }else if(path.equals("/reading/bookapi/video_tab/multi_video_model/v1/")){
                calls.add("tab");
                String id=req.url().queryParameter("video_id");
                JSONObject response=new JSONObject().put("video_list",new JSONArray().put(row(id)));
                data=new JSONObject().put("code",0).put("data",new JSONObject().put(id,response)).toString();
            }else throw new AssertionError("unexpected extra request");
            return new Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("fixture")
                .body(ResponseBody.create(data,null)).build();
        }).build();
        try{
            var repo=new ContentRepository(client,now::get);
            repo.setDeviceIdentity(Map.of("device_id","123456789012345678","iid","223456789012345678"));
            var resolver=new BatchPlaybackResolver(repo,now::get);
            var d=resolver.detail("100");
            check(calls.equals(List.of("web","detail-b","detail-a"))&&d.getEpisodes().equals(List.of("201","202"))
                && d.getContentType()==1 && d.getVideoPlatform()==3,"partial web list and detail host outage recover from the ordered App list");
            calls.clear();
            var a=resolver.resolve("100","201",List.of("202"),720,false,Set.of(),d.getContentType(),d.getVideoPlatform());
            check(a.getUrl().endsWith("/201")&&calls.equals(List.of("batch","tab")),"typed batch with an empty body moves directly to the video tab");
            calls.clear();now.addAndGet(90000);
            var b=resolver.resolve("100","202",List.of(),720,true,Set.of(),d.getContentType(),d.getVideoPlatform());
            check(b.getUrl().endsWith("/202")&&calls.equals(List.of("tab")),"a new episode 90 seconds later still uses the successful tab");
            calls.clear();now.addAndGet(90001);resolver.invalidate("100","201");
            resolver.resolve("100","201",List.of(),720,false,Set.of(),d.getContentType(),d.getVideoPlatform());
            check(calls.equals(List.of("batch","tab")),"tab promotion has a fixed expiry even after successful preloads");
        }finally{client.connectionPool().evictAll();client.dispatcher().executorService().shutdownNow();}
    }
    private static void metadata()throws Exception{
        File root=Files.createTempDirectory(new File(".").toPath(),"tv-meta-test").toFile();
        try{
            AtomicLong now=new AtomicLong(1800000000000L);
            TvMetadata first=new TvMetadata(root,now::get), reopened=new TvMetadata(root,now::get);
            Series series=new Series("100","测试一","","","","");
            CatalogPage page=new CatalogPage(List.of(series),true,null);
            Detail album=new Detail(series,List.of("42","41"),1001);
            Function0<Detail> down=()->{throw new IllegalStateException("offline");};
            Function0<CatalogPage> offline=()->{throw new IllegalStateException("offline");};
            check(!first.page("rank/real",1,()->page).getStale(),"live rank is returned as fresh");
            check(Objects.requireNonNull(root.listFiles()).length==1,"snapshot file was created");
            var saved=reopened.page("rank/real",1,offline);
            check(saved.getStale()&&!saved.getValue().getHasMore()&&saved.getValue().getItems().equals(page.getItems()),"restarted app gets a single validated page without invented pagination");
            mustFail(()->reopened.page("rank/real",2,offline),"page two never repeats cached first page");
            mustFail(()->reopened.page("category/real",1,offline),"rank cannot leak into category");
            check(reopened.page("rank/real",1,()->new CatalogPage(List.of(),false,null)).getStale(),"empty reply does not overwrite a good snapshot");
            check(reopened.publicTitles().equals(List.of(series)),"public snapshots supply searchable titles");
            first.detail("owner-a","100",()->album);
            var restored=reopened.detail("owner-a","100",down);
            check(restored.getStale()&&restored.getValue().equals(album),"album content type and exact episode order survive a restart");
            mustFail(()->reopened.detail("owner-b","100",down),"different account cannot read another account's episode cache");
            mustFail(()->reopened.detail("owner-a","101",down),"different series cannot use a saved episode list");
            mustFail(()->reopened.detail("owner-a","101",()->album),"mismatched live series is rejected");
            RequestScope scope=new RequestScope();
            mustFail(()->scope.run(()->reopened.detail("owner-a","100",()->{scope.cancel();return down.invoke();})),"navigation cancellation cannot be mistaken for offline recovery");
            now.decrementAndGet();
            mustFail(()->reopened.detail("owner-a","100",down),"clock rollback invalidates saved detail");
            now.incrementAndGet();
            File detail=Objects.requireNonNull(root.listFiles((d,n)->n.startsWith("detail-")))[0];
            String original=Files.readString(detail.toPath());
            Files.writeString(detail.toPath(),new JSONObject(original).put("episodes",new JSONArray(List.of("42","42"))).toString());
            mustFail(()->reopened.detail("owner-a","100",down),"duplicate episode IDs in cache rejected");
            Files.writeString(detail.toPath(),"{");
            mustFail(()->reopened.detail("owner-a","100",down),"corrupt metadata cannot cause a fake successful lookup");
            Detail updated=new Detail(series,List.of("42","41","43"),1001);
            check(!reopened.detail("owner-a","100",()->updated).getStale()&&first.detail("owner-a","100",down).getValue().equals(updated),"network recovery replaces damaged snapshot");
            now.addAndGet(86400001);
            mustFail(()->reopened.detail("owner-a","100",down),"episode snapshot expires after one day");
            now.addAndGet(7L*86400000);
            mustFail(()->reopened.page("rank/real",1,offline),"list snapshot expires after seven days");
            for(int i=0;i<16;i++)first.page("category/"+i,1,()->page);
            check(Objects.requireNonNull(root.listFiles((d,n)->n.startsWith("page-"))).length==12,"page cache stays bounded");
        }finally{
            for(File f:Objects.requireNonNull(root.listFiles()))Files.delete(f.toPath());
            Files.delete(root.toPath());
        }
    }
    public static void main(String[] args)throws Exception{
        streams();routes();appDetails();metadata();
        System.out.println("RESILIENCE_CHECKS_PASSED="+checks);
    }
}
