// SPDX-License-Identifier: GPL-3.0-only
package com.hgtv.star.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class MetadataResult<T>(val value: T,val stale: Boolean)

/** Worker-thread only. Public listings are shared, ordered episode IDs are scoped to one library. */
class TvMetadata(private val directory: File,private val clock: () -> Long) {
    private val idPattern=Regex("[0-9]{1,30}")
    private val detailAge=TimeUnit.HOURS.toMillis(24)
    private val limit=256*1024
    private fun file(kind: String,key: String): File {
        val digest=MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        return File(directory,kind+"-"+digest.joinToString("") { "%02x".format(it.toInt() and 255) }+".json")
    }
    private fun files(kind: String)=directory.listFiles().orEmpty()
        .filter { it.name.startsWith("$kind-") && it.name.endsWith(".json") }.sortedByDescending { it.lastModified() }
    @Synchronized private fun read(file: File): String? = runCatching {
        if(file.length() in 1L..limit.toLong())file.readText() else null
    }.getOrNull()
    @Synchronized private fun write(kind: String,key: String,body: String,max: Int) {
        // The cache is disposable. Low storage and failed writes must not break a successful request.
        runCatching {
            if(body.toByteArray().size>limit)return
            directory.mkdirs()
            val tmp=File.createTempFile("meta-", ".tmp",directory)
            try {
                tmp.writeText(body)
                val target=file(kind,key)
                // Android replaces atomically. Windows JVM renameTo cannot overwrite an existing file.
                if(!tmp.renameTo(target)){
                    if(!target.isFile)return
                    tmp.copyTo(target,overwrite=true)
                }
                files(kind).drop(max).forEach { it.delete() }
            }finally{tmp.delete()}
        }
    }
    private fun <T> load(seconds: Long,action: () -> T): T =
        RequestScope.withDeadline(System.nanoTime()+TimeUnit.SECONDS.toNanos(seconds),action)

    fun page(key: String,number: Int,fetch: () -> CatalogPage): MetadataResult<CatalogPage> {
        RequestScope.ensureActive()
        if(number!=1)return MetadataResult(load(10,fetch),false)
        val saved=read(file("page",key))?.let { CatalogSnapshot.decode(it,clock()) }
        val current=try {
            load(if(saved==null)10 else 4,fetch).also {
                if(it.items.isEmpty() && saved!=null)throw IOException("目录为空")
            }
        } catch(error: Exception) {
            RequestScope.ensureActive()
            if(saved==null)throw error
            return MetadataResult(saved.copy(hasMore=false),true)
        }
        RequestScope.ensureActive()
        if(current.items.isNotEmpty()){
            val snapshot=CatalogSnapshot.encode(current.items,false,clock())
            if(CatalogSnapshot.decode(snapshot,clock())!=null)write("page",key,snapshot,12)
        }
        return MetadataResult(current,false)
    }

    fun publicTitles(): List<Series> = runCatching {
        files("page").take(12).flatMap { f ->
            read(f)?.let { CatalogSnapshot.decode(it,clock()) }?.items.orEmpty()
        }.distinctBy { it.id }
    }.getOrDefault(emptyList())

    private fun valid(id: String,d: Detail): Boolean =
        d.series.id==id && d.series.title.isNotBlank() && d.contentType in 0..65535 && d.videoPlatform in 1..65535 &&
        d.episodes.size in 1..2000 && d.episodes.all { idPattern.matches(it) } && d.episodes.toSet().size==d.episodes.size

    private fun savedDetail(key: String,id: String): Detail? = runCatching {
        val data=JSONObject(read(file("detail",key)) ?: return null)
        val saved=data.getLong("savedAt")
        require(saved>0 && clock()-saved in 0..detailAge)
        val rows=data.getJSONArray("episodes")
        require(rows.length() in 1..2000)
        val episodes=List(rows.length()){ rows.get(it) as String }
        Detail(Series.fromJson(data.getJSONObject("series")),episodes,data.getInt("contentType"),data.getInt("videoPlatform")).takeIf { valid(id,it) }
    }.getOrNull()

    fun detail(owner: String,id: String,fetch: () -> Detail): MetadataResult<Detail> {
        require(idPattern.matches(id))
        RequestScope.ensureActive()
        val key="$owner/$id"
        val saved=savedDetail(key,id)
        val result=try {
            load(if(saved==null)16 else 4,fetch).also {
                if(it.series.id!=id || it.episodes.isEmpty())throw IOException("未获取到所选分集")
            }
        } catch(error: Exception) {
            RequestScope.ensureActive()
            if(saved==null)throw error
            return MetadataResult(saved,true)
        }
        RequestScope.ensureActive()
        if(valid(id,result)){
            val data=JSONObject().put("series",result.series.copy(description=result.series.description.take(1500)).toJson())
                .put("episodes",JSONArray(result.episodes)).put("contentType",result.contentType)
                .put("videoPlatform",result.videoPlatform).put("savedAt",clock())
            write("detail",key,data.toString(),32)
        }
        return MetadataResult(result,false)
    }
}
