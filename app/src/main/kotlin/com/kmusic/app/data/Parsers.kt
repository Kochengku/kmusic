package com.kmusic.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

// Pure functions from API answers to models, so they can be tested without a network.

fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

private fun JSONObject.text(name: String): String = if (isNull(name)) "" else optString(name).trim()

private fun String.encoded(): String = URLEncoder.encode(this, "UTF-8").replace("+", "%20")

private fun String.https(): String = if (startsWith("http://")) "https://" + drop(7) else this

/** "http://creativecommons.org/licenses/by-nc-sa/3.0/" becomes "CC BY-NC-SA 3.0". */
fun licenseName(url: String): String {
    val parts = url.substringAfter("creativecommons.org/", "").trim('/').split('/')
    return when {
        parts.size >= 2 && parts[0] == "licenses" -> ("CC " + parts[1].uppercase() + " " + parts.getOrElse(2) { "" }).trim()
        parts[0] == "publicdomain" -> if (parts.getOrNull(1) == "zero") "CC0" else "Domain publik"
        else -> ""
    }
}

// Audius

private fun art(o: JSONObject?, size: String = "480x480") = o?.text(size).orEmpty()

fun audiusTracks(data: JSONArray?): List<Track> = data.objects().mapNotNull { t ->
    val access = t.optJSONObject("access")
    if (t.optBoolean("is_stream_gated") || access?.optBoolean("stream", true) == false ||
        !t.optBoolean("is_streamable", true) || t.optBoolean("is_delete")
    ) return@mapNotNull null
    val user = t.optJSONObject("user") ?: return@mapNotNull null
    val id = t.text("id").ifEmpty { return@mapNotNull null }
    Track(
        key = "AUDIUS:$id", source = Source.AUDIUS, title = t.text("title"), artist = user.text("name"),
        streamUrl = "https://api.audius.co/v1/tracks/$id/stream?app_name=Kmusic",
        artistId = user.text("id"), artwork = art(t.optJSONObject("artwork")),
        durationMs = t.optLong("duration") * 1000, license = t.text("license").ifEmpty { "Diunggah artis di Audius" },
        pageUrl = "https://audius.co" + t.text("permalink"), genre = t.text("genre"),
        bpm = t.optDouble("bpm", 0.0).toFloat().takeIf { it.isFinite() } ?: 0f,
    )
}

fun audiusAlbums(data: JSONArray?): List<Album> = data.objects().filter { it.text("id").isNotEmpty() }.map {
    Album(
        Source.AUDIUS, it.text("id"), it.text("playlist_name"),
        it.optJSONObject("user")?.text("name").orEmpty(), art(it.optJSONObject("artwork")),
    )
}

fun audiusArtists(data: JSONArray?): List<Artist> = data.objects().filter { it.text("id").isNotEmpty() }.map {
    Artist(Source.AUDIUS, it.text("id"), it.text("name"), art(it.optJSONObject("profile_picture")))
}

// Internet Archive

fun archiveAlbums(json: JSONObject): List<Album> =
    json.optJSONObject("response")?.optJSONArray("docs").objects().map {
        val id = it.text("identifier")
        val creator = it.optJSONArray("creator")?.let { a -> a.optString(0) } ?: it.text("creator")
        Album(Source.ARCHIVE, id, it.text("title").ifEmpty { id }, creator, "https://archive.org/services/img/$id")
    }

/** Archive lengths come as "205.32", "12:40" or "1:02:03". */
fun archiveLengthMs(text: String): Long =
    (text.split(':').fold(0.0) { sum, part -> sum * 60 + (part.toDoubleOrNull() ?: 0.0) } * 1000).toLong()

private val leadingNumber = Regex("""^\d{1,3}\s*[-._ ]+\s*""")

fun archiveTracks(json: JSONObject): List<Track> {
    val meta = json.optJSONObject("metadata") ?: return emptyList()
    val license = licenseName(meta.text("licenseurl"))
    if (license.isEmpty()) return emptyList()
    val id = meta.text("identifier")
    val album = meta.text("title").ifEmpty { id }
    val creator = meta.optJSONArray("creator")?.optString(0) ?: meta.text("creator")
    fun url(name: String) = "https://archive.org/download/$id/" + name.split('/').joinToString("/") { it.encoded() }
    return json.optJSONArray("files").objects()
        .filter { it.text("name").endsWith(".mp3", true) }
        // The same song can exist as original and as smaller MP3; group them and keep both.
        .groupBy { it.text("original").ifEmpty { it.text("name") }.substringBeforeLast('.') }
        .map { (stem, files) ->
            val best = files.maxBy { it.optLong("size") }
            val small = files.minBy { it.optLong("size") }
            val name = best.text("title").ifEmpty { stem.substringAfterLast('/').replace('_', ' ') }
            Track(
                key = "ARCHIVE:$id/${best.text("name")}", source = Source.ARCHIVE,
                title = name.replace(leadingNumber, "").ifEmpty { name },
                artist = best.text("creator").ifEmpty { best.text("artist") }.ifEmpty { creator }.ifEmpty { album },
                streamUrl = url(best.text("name")),
                lowUrl = if (small === best) "" else url(small.text("name")),
                artistId = creator, album = album, albumId = id,
                artwork = "https://archive.org/services/img/$id",
                durationMs = archiveLengthMs(best.text("length")), license = license,
                pageUrl = "https://archive.org/details/$id", genre = "",
            )
        }
}

// Wikimedia Commons

private val tags = Regex("<[^>]+>")

fun commonsTracks(json: JSONObject): List<Track> =
    json.optJSONObject("query")?.optJSONArray("pages").objects().sortedBy { it.optInt("index") }.mapNotNull { page ->
        val info = page.optJSONArray("videoinfo").objects().firstOrNull() ?: return@mapNotNull null
        val meta = info.optJSONObject("extmetadata") ?: return@mapNotNull null
        fun value(name: String) = meta.optJSONObject(name)?.text("value").orEmpty()
            .replace(tags, "").replace("&amp;", "&").replace("&nbsp;", " ").replace("&#160;", " ").trim()
        val license = value("LicenseShortName").ifEmpty { return@mapNotNull null }
        if (info.text("mime") == "audio/midi") return@mapNotNull null
        Track(
            key = "COMMONS:${page.optLong("pageid")}", source = Source.COMMONS,
            title = value("ObjectName").ifEmpty { page.text("title").removePrefix("File:").substringBeforeLast('.') },
            artist = value("Artist").lineSequence().firstOrNull().orEmpty().take(80).ifEmpty { "Wikimedia Commons" },
            streamUrl = info.text("url").substringBefore('?').https(),
            durationMs = (info.optDouble("duration", 0.0) * 1000).toLong(),
            license = license, pageUrl = info.text("descriptionurl"),
        )
    }

// Openverse and Jamendo

fun jamendoLowUrl(url: String): String =
    if ("jamendo.com" in url && "format=mp32" in url) url.replace("format=mp32", "format=mp31") else ""

fun openverseTracks(json: JSONObject): List<Track> = json.optJSONArray("results").objects().map {
    val url = it.text("url").https()
    Track(
        key = "OPENVERSE:${it.text("id")}", source = Source.OPENVERSE, title = it.text("title"),
        artist = it.text("creator").ifEmpty { it.text("provider") }, streamUrl = url, lowUrl = jamendoLowUrl(url),
        album = it.optJSONObject("audio_set")?.text("title").orEmpty(), artwork = it.text("thumbnail"),
        durationMs = it.optLong("duration"),
        license = licenseName(it.text("license_url")).ifEmpty { "CC " + it.text("license").uppercase() },
        pageUrl = it.text("foreign_landing_url").https(),
    )
}

fun jamendoTracks(json: JSONObject): List<Track> = json.optJSONArray("results").objects().map {
    val url = it.text("audio").https()
    Track(
        key = "JAMENDO:${it.text("id")}", source = Source.JAMENDO, title = it.text("name"),
        artist = it.text("artist_name"), artistId = it.text("artist_id"), streamUrl = url, lowUrl = jamendoLowUrl(url),
        album = it.text("album_name"), albumId = it.text("album_id"),
        artwork = it.text("image").ifEmpty { it.text("album_image") }.https(),
        durationMs = it.optLong("duration") * 1000, license = licenseName(it.text("license_ccurl")),
        pageUrl = it.text("shareurl").https(),
        genre = it.optJSONObject("musicinfo")?.optJSONObject("tags")?.optJSONArray("genres")?.optString(0).orEmpty(),
    )
}

// YouTube

private val youtubeId = Regex("""(?:youtu\.be/|youtube\.com/(?:watch\?(?:.*&)?v=|embed/|shorts/|live/))([A-Za-z0-9_-]{11})""")

fun youtubeVideoId(text: String): String? = youtubeId.find(text)?.groupValues?.get(1)

data class Video(val id: String, val title: String, val channel: String, val artwork: String)

fun youtubeVideos(json: JSONObject): List<Video> = json.optJSONArray("items").objects().mapNotNull {
    val id = it.optJSONObject("id")?.text("videoId").orEmpty().ifEmpty { return@mapNotNull null }
    val s = it.optJSONObject("snippet") ?: return@mapNotNull null
    Video(
        id, s.text("title").replace("&amp;", "&").replace("&#39;", "'").replace("&quot;", "\""),
        s.text("channelTitle"), "https://i.ytimg.com/vi/$id/mqdefault.jpg",
    )
}
