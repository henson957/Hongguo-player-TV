// Added for the local TV adaptation, 2026-11-07. GPL-3.0-only.
package com.hgtv.star.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URI

open class NoCompatibleStreamException @JvmOverloads constructor(
    message: String, val unsupportedCodecOnly: Boolean = false
): IOException(message)
class PublicPreviewException: NoCompatibleStreamException("只找到网页短预览，暂无本机可播的完整片源")
class ProtectedWebPlaybackException: IOException("此集正片请在红果 App 观看")

/** Parse declared stream records only; never search recommendations for video URLs. */
object PlaybackStreams {
    private val hevc=setOf("bytevc1","bvc1","hevc","h265","h.265","hev1","hvc1","video/hevc")
    private val unsupported=setOf("bytevc2","bvc2","h266","vvc","av1","vp9")
    private val addressFields=listOf("main_url","play_url","backup_url","backup_url_1","backup_url_2","backup_urls","url_list")
    private val publicClipPath=Regex("/video/public/([0-9]{1,30})/[1-9][0-9]{1,3}p\\.mp4")
    private val resolutionKey=Regex("(?i)(?:video_)?([1-9][0-9]{2,3})p?")
    private data class Choice(val stream: StreamInfo,val quality: Int,val avc: Boolean)
    private fun objectOf(value: Any?): JSONObject? = when(value) {
        is JSONObject -> value
        is String -> runCatching { JSONObject(value) }.getOrNull()
        else -> null
    }
    private fun url(value: String): String? {
        val cleaned=cleanUrl(value).trim()
        if(cleaned.length !in 8..16384)return null
        return runCatching {
            val parsed=URI(cleaned)
            cleaned.takeIf { parsed.scheme?.lowercase() in setOf("http","https")&&!parsed.host.isNullOrBlank()&&parsed.userInfo==null }
        }.getOrNull()
    }
    private fun address(value: String,seed: String): String? {
        url(value)?.let { return it }
        runCatching { String(decode64(value),Charsets.UTF_8) }.getOrNull()?.let { url(it)?.let { direct -> return direct } }
        if(seed.isNotBlank())runCatching { MediaCrypto.decryptUrl(value,decode64(seed)) }.getOrNull()?.let { url(it)?.let { decoded -> return decoded } }
        return null
    }
    private fun addresses(row: JSONObject): List<String> {
        val result=mutableListOf<String>()
        fun collect(value: Any?,depth: Int=0) {
            if(depth>3 || result.size>=16)return
            when(value) {
                is String -> if(value.isNotBlank() && value.length<=32768)result+=value
                is JSONArray -> for(i in 0 until minOf(16,value.length()))collect(value.opt(i),depth+1)
            }
        }
        addressFields.forEach { collect(row.opt(it)) }
        return result.distinct()
    }
    private fun quality(row: JSONObject,meta: JSONObject,key: String): Int {
        for(value in listOf(row.str("quality_desc"),row.str("definition"),meta.str("definition"),
            row.str("gear_des_key").split('|').firstOrNull { it.startsWith("4:") }?.substringAfter(':').orEmpty())) {
            val n=ContentRepository.qualityNumber(value)
            if(n>0)return n
        }
        val width=meta.optInt("vwidth",meta.optInt("width",row.optInt("vwidth",row.optInt("width"))))
        val height=meta.optInt("vheight",meta.optInt("height",row.optInt("vheight",row.optInt("height"))))
        if(width>0&&height>0)return minOf(width,height)
        for(value in listOf(row.str("height"),row.str("vheight"),row.str("quality"))) {
            val n=ContentRepository.qualityNumber(value)
            if(n in 100..9999)return n
        }
        // Array positions and video_0 / video_1 are not resolution hints.
        return resolutionKey.matchEntire(key)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }
    /** Resource identity stays internal; signed URLs and media keys must never enter diagnostics. */
    fun fingerprint(stream: StreamInfo): String {
        val digest=java.security.MessageDigest.getInstance("SHA-256")
        digest.update(stream.url.toByteArray(Charsets.UTF_8));digest.update(0.toByte())
        stream.key?.let { digest.update(it) }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }
    @JvmOverloads
    fun select(info: JSONObject,maxQuality: Int=1080,rejected: Set<String> = emptySet(),allowHevc: Boolean = false): StreamInfo {
        val entries=mutableListOf<Pair<String,JSONObject>>()
        val list=info.opt("video_list")
        when(list) {
            is JSONObject -> list.keys().asSequence().filterIsInstance<String>().sorted().forEach { key -> objectOf(list.opt(key))?.let { entries+=key to it } }
            is JSONArray -> for(i in 0 until list.length())objectOf(list.opt(i))?.let { entries+="" to it }
            else -> if(addresses(info).isNotEmpty())entries+="" to info
        }
        val codecs=linkedSetOf<String>()
        val choices=mutableListOf<Choice>()
        var badAddresses=0
        var badKeys=0
        var unsupportedCount=0
        var hasPreview=false
        for((key,row) in entries) {
            val meta=objectOf(row.opt("video_meta")) ?: JSONObject()
            val gear=row.str("gear_des_key").split('|').firstOrNull { it.startsWith("2:") }?.substringAfter(':').orEmpty()
            val codec=row.str("codec_type").ifEmpty { meta.str("codec_type") }.ifEmpty { gear }.lowercase()
            codecs+=codec.ifEmpty { "unknown" }.replace(Regex("[^a-z0-9._-]"),"").take(24)
            if(codec in unsupported || (!allowHevc && codec in hevc)){unsupportedCount++;continue}
            val raw=addresses(row)
            if(raw.isEmpty()){badAddresses++;continue}
            val seed=row.str("key_seed").ifEmpty { info.str("key_seed") }
            val resolved=raw.mapNotNull { address(it,seed) }.distinct().filterNot {
                val preview=publicClipEpisode(it)!=null
                if(preview)hasPreview=true
                preview
            }
            if(resolved.isEmpty()){badAddresses++;continue}
            val encryption=objectOf(row.opt("encrypt_info")) ?: JSONObject()
            val spade=row.str("spade_a").ifEmpty { encryption.str("spade_a") }
            val method=row.str("encryption_method").ifEmpty { encryption.str("encryption_method") }
            val encrypted=spade.isNotEmpty()||encryption.opt("encrypt") in listOf(true,1,"1","true")||method=="cenc-aes-ctr"
            val contentKey=if(encrypted)runCatching { MediaCrypto.deriveKey(spade) }.getOrNull() else null
            if(encrypted&&contentKey==null){badKeys++;continue}
            val q=quality(row,meta,key)
            val label=if(q>0)q.toString()+"P" else "自动"
            val avc=codec in setOf("h264","avc","avc1")
            for(url in resolved){
                choices+=Choice(StreamInfo(url,contentKey,label),q,avc)
            }
        }
        val sorted=choices.sortedWith(compareByDescending<Choice> { it.quality }.thenByDescending { it.avc })
        var minimumAboveCeiling=Int.MAX_VALUE
        var attempted=0
        for(choice in sorted){
            if(choice.quality>maxQuality){
                minimumAboveCeiling=minOf(minimumAboveCeiling,choice.quality)
            }else if(rejected.isNotEmpty() && fingerprint(choice.stream) in rejected){
                attempted++
            }else{
                return choice.stream
            }
        }
        if(hasPreview)throw PublicPreviewException()
        if(!allowHevc && unsupportedCount==entries.size && codecs.any { it in hevc }){
            throw NoCompatibleStreamException("本机未检测到 H.265 解码器，本集也没有可用的 H.264 片源，请换一部剧试试",true)
        }
        val details=mutableListOf("${entries.size}档","编码：${codecs.joinToString("/").ifEmpty { "无" }}")
        if(badAddresses>0)details+="无效地址$badAddresses"
        if(badKeys>0)details+="密钥异常$badKeys"
        if(minimumAboveCeiling<Int.MAX_VALUE)details+="另有 ${minimumAboveCeiling}P 起的候选，高于本次上限 ${maxQuality}P"
        if(attempted>0)details+="本次已排除 ${attempted} 个失败地址"
        throw NoCompatibleStreamException(
            "接口未返回兼容视频（${details.joinToString("；")}）",
            unsupportedCount>0 && unsupportedCount==entries.size
        )
    }
    internal fun webModel(html: String,seriesID: String,videoID: String): JSONObject {
        val loader=ContentRepository.extractRouter(html).optJSONObject("loaderData")
            ?: throw IOException("网页播放数据缺失")
        val pages=loader.keys().asSequence().filterIsInstance<String>().filter { it.startsWith("player_") }.mapNotNull { objectOf(loader.opt(it)) }.toList()
        val page=pages.firstOrNull {
            it.str("series_id").ifEmpty { it.optJSONObject("seriesDetail")?.str("series_id").orEmpty() }==seriesID&&it.str("vid").ifEmpty { it.str("video_id") }==videoID
        } ?: throw IOException("网页未返回所选分集，无法确认播放地址")
        objectOf(page.opt("video_player_info"))?.let { return it }
        val hasPreview=org.jsoup.Jsoup.parse(html).select("script[type=application/ld+json]").any { script ->
            val data=objectOf(script.data())
            data?.str("@type")=="VideoObject" && publicClipEpisode(data.str("contentUrl"))==videoID
        }
        if(hasPreview)throw PublicPreviewException()
        if(page.optBoolean("protectedPlayback"))throw ProtectedWebPlaybackException()
        throw IOException("网页未提供本集播放信息")
    }

    /** Canonical public clips are short previews, including when listed as backup URLs. */
    private fun publicClipEpisode(address: String): String? {
        if(!address.contains("/video/public/"))return null
        val uri=runCatching { URI(address) }.getOrNull() ?: return null
        if(!"hongguoduanju.com".equals(uri.host,ignoreCase=true))return null
        return publicClipPath.matchEntire(uri.path.orEmpty())?.groupValues?.get(1)
    }
    @JvmOverloads
    fun web(html: String,seriesID: String,videoID: String,maxQuality: Int=1080,rejected: Set<String> = emptySet()): StreamInfo =
        select(webModel(html,seriesID,videoID),maxQuality,rejected)

    /** The official creator share page sends its actual data in a deferred SSR script attribute. */
    internal fun creatorWeb(html: String, maxQuality: Int, rejected: Set<String>, allowHevc: Boolean = false): StreamInfo {
        val pageKey="video-pugc-share_page"
        val routerPage=runCatching {
            ContentRepository.extractRouter(html).optJSONObject("loaderData")
                ?.optJSONObject(pageKey)?.optJSONObject("pageData")?.optJSONObject("series_data")
        }.getOrNull()
        val video=routerPage ?: org.jsoup.Jsoup.parse(html).select("script[data-fn-args]")
            .asSequence().mapNotNull { script ->
                val args=runCatching { JSONArray(script.attr("data-fn-args")) }.getOrNull()
                if(args?.optString(0)==pageKey && args.optString(1)=="pageData")
                    args.optJSONObject(2)?.optJSONObject("series_data")
                else null
            }.firstOrNull() ?: throw IOException("分享页暂未提供本集播放信息")
        val address=video.str("play_url")
        if(address.isBlank())throw IOException("分享页暂未提供本集播放地址")
        val dimensions=video.optJSONObject("video_meta")
        val stream=JSONObject().put("main_url",address)
            .put("width",dimensions?.optInt("width") ?: 0).put("height",dimensions?.optInt("height") ?: 0)
        return select(stream,maxQuality,rejected,allowHevc)
    }
}

