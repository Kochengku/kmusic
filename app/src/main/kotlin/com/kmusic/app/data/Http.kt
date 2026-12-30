package com.kmusic.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

const val USER_AGENT = "Kmusic/1.0 (Android)"

class HttpError(val code: Int) : IOException("HTTP $code")

/** Reads JSON from the sources. Answers are kept on disk and reused when the source is offline. */
class Http(context: Context) {
    val cache = Cache(File(context.cacheDir, "api"), 20L * 1024 * 1024)

    private val client = OkHttpClient.Builder()
        .cache(cache)
        .callTimeout(25, TimeUnit.SECONDS)
        .addInterceptor { it.proceed(it.request().newBuilder().header("User-Agent", USER_AGENT).build()) }
        .addNetworkInterceptor { chain ->
            val response = chain.proceed(chain.request())
            if (!response.isSuccessful) return@addNetworkInterceptor response
            // Openverse allows 10 anonymous searches a day, so its answers stay fresh for a day.
            val age = if (chain.request().url.host == "api.openverse.org") 86_400 else 900
            response.newBuilder().removeHeader("Pragma").removeHeader("Vary")
                .header("Cache-Control", "max-age=$age").build()
        }
        .build()

    suspend fun json(url: String): JSONObject = runInterruptible(Dispatchers.IO) {
        try {
            read(Request.Builder().url(url).build())
        } catch (e: IOException) {
            try {
                read(Request.Builder().url(url).cacheControl(CacheControl.FORCE_CACHE).build())
            } catch (_: IOException) {
                throw e
            }
        }
    }

    private fun read(request: Request): JSONObject = client.newCall(request).execute().use {
        if (!it.isSuccessful) throw HttpError(it.code)
        try {
            JSONObject(it.body.string())
        } catch (e: org.json.JSONException) {
            throw IOException("Jawaban sumber tidak terbaca", e)
        }
    }
}
