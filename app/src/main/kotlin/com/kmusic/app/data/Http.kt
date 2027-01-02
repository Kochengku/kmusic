package com.kmusic.app.data

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

const val USER_AGENT = "Kmusic/1.0 (Android)"

class HttpError(val code: Int, val body: String = "") : IOException("HTTP $code")

/** Reads JSON from the sources. Answers are kept on disk and reused when the source is offline. */
class Http(private val context: Context) {
    val cache = Cache(File(context.cacheDir, "api"), 20L * 1024 * 1024)

    private val client = OkHttpClient.Builder()
        .cache(cache)
        // On a weak signal an answer may take long; it is given up only when nothing arrives any more.
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).callTimeout(60, TimeUnit.SECONDS)
        .addInterceptor { it.proceed(it.request().newBuilder().header("User-Agent", USER_AGENT).build()) }
        .addNetworkInterceptor { chain ->
            val response = chain.proceed(chain.request())
            if (!response.isSuccessful) return@addNetworkInterceptor response
            // Openverse allows 10 anonymous searches a day, and YouTube 100 per key for all users together. So their answers
            // stay for a day, and searches of YouTube until their folder goes, which is a week at most.
            val url = chain.request().url
            val age = if (url.encodedPath == "/youtube/v3/search") 604_800 else if (url.host in setOf("api.openverse.org", "www.googleapis.com")) 86_400 else 900
            response.newBuilder().removeHeader("Pragma").removeHeader("Vary")
                .header("Cache-Control", "max-age=$age").build()
        }
        .build()

    /**
     * YouTube data may be kept for 30 days at most. It lives in a folder named after the current week,
     * and folders of earlier weeks are deleted, so nothing gets older than seven days.
     */
    private val youtube by lazy {
        val now = "youtube-" + System.currentTimeMillis() / 604_800_000
        dropYouTube(except = now)
        client.newBuilder().cache(Cache(File(context.cacheDir, now), 5L * 1024 * 1024)).build()
    }

    fun dropYouTube(except: String = "") {
        context.cacheDir.listFiles { f -> f.name.startsWith("youtube-") && f.name != except }?.forEach { it.deleteRecursively() }
    }

    fun size(): Long = cache.size() + (youtube.cache?.size() ?: 0)

    fun clear() {
        cache.evictAll()
        youtube.cache?.evictAll()
    }

    suspend fun json(url: String): JSONObject = load(client, Request.Builder().url(url).build())

    /** The key travels in a header, so it never ends up in a stored address or a log. */
    suspend fun youtube(url: String, key: String, cacheOnly: Boolean): JSONObject {
        val request = Request.Builder().url(url).header("X-Goog-Api-Key", key)
            .header("X-Android-Package", context.packageName).header("X-Android-Cert", signature).build()
        if (!cacheOnly) return load(youtube, request)
        return try {
            runInterruptible(Dispatchers.IO) { read(youtube, request.newBuilder().cacheControl(CacheControl.FORCE_CACHE).build()) }
        } catch (_: HttpError) {
            throw YouTubeError("Jatah pencarian lagu populer hari ini habis. Kembali tersedia sekitar pukul 15.00 WIB", quota = true)
        }
    }

    /** Lets Google accept a key that is locked to this app and its signature. */
    @Suppress("DEPRECATION")
    private val signature: String by lazy {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        val bytes = MessageDigest.getInstance("SHA-1").digest(info.signatures!![0].toByteArray())
        bytes.joinToString("") { "%02X".format(it) }
    }

    private suspend fun load(client: OkHttpClient, request: Request): JSONObject = runInterruptible(Dispatchers.IO) {
        try {
            try {
                read(client, request)
            } catch (e: HttpError) {
                // Busy for a moment is no failure yet. Openverse's 429 lasts for the day, so it is not asked again.
                if (e.code !in 500..504 && (e.code != 429 || request.url.host == "api.openverse.org")) throw e
                Thread.sleep(1_500)
                read(client, request)
            }
        } catch (e: IOException) {
            try {
                read(client, request.newBuilder().cacheControl(CacheControl.FORCE_CACHE).build())
            } catch (_: IOException) {
                throw e
            }
        }
    }

    private fun read(client: OkHttpClient, request: Request): JSONObject = client.newCall(request).execute().use {
        val body = it.body.string()
        if (!it.isSuccessful) throw HttpError(it.code, body)
        try {
            // Some sources answer with a bare list.
            JSONObject(if (body.startsWith("[")) "{\"items\":$body}" else body)
        } catch (e: org.json.JSONException) {
            throw IOException("Jawaban sumber tidak terbaca", e)
        }
    }
}
