package com.kmusic.app.data

import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId

/** A video or a public playlist. It only plays in YouTube's own player, never in our queue. */
data class Video(
    val id: String, val title: String, val channel: String, val artwork: String, val durationMs: Long = 0, val playlist: Boolean = false,
)

data class VideoPage(val videos: List<Video>, val next: String)

/** YouTube makes these from the record itself: official sound, and the picture is nothing but the cover. */
val Video.coverOnly get() = channel.endsWith(TOPIC)
private const val TOPIC = " - Topic"
private const val COVER_ONLY = "Audio resmi"

/** For history, likes and playlists. Without an audio address, so our own player can never take it. */
fun Video.toTrack() = Track(
    key = "YOUTUBE:$id", source = Source.YOUTUBE, title = title, artist = channel.removeSuffix(TOPIC), streamUrl = "", artwork = artwork,
    durationMs = durationMs, license = if (coverOnly) COVER_ONLY else "Video", pageUrl = "https://www.youtube.com/watch?v=$id",
)

/** The same picture in 1280 x 720. Not every video has it, so the small one stays below or takes over. */
fun sharp(artwork: String) = artwork.replace("/mqdefault", "/maxresdefault")

fun Track.toVideo() = Video(key.substringAfter(':'), title, if (license == COVER_ONLY) artist + TOPIC else artist, artwork, durationMs)

private val extras = Regex("""\s*[(\[][^)\]]*\b(official|video|audio|visuali[sz]er|lyrics?|lirik|mv|m/v|live|hd|4k|remaster(ed)?|clip|karaoke)\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)

/** "Dewa 19 - Kangen (Official Video) | Aquarius" is the song "Dewa 19 - Kangen". */
fun songName(title: String): String = title.replace(extras, "").substringBefore(" | ").substringBefore("｜").trim().ifEmpty { title }

/** [SONGS] prefers recordings that show only their cover. */
enum class Kind { SONGS, VIDEOS, PLAYLISTS }

sealed interface VideoAsk {
    data class Search(val query: String, val kind: Kind = Kind.SONGS) : VideoAsk
    /** The music chart of one country. */
    data class Trending(val region: String) : VideoAsk
}

/** Few letters or spaces more are the same search, and the answer is already here. */
fun plainQuery(q: String) = q.trim().lowercase().split(Regex("\\s+")).joinToString(" ")

class YouTubeError(message: String, val quota: Boolean = false) : IOException(message)

/**
 * YouTube Data API v3. A key gets 100 searches a day; every other call shares 10,000 units and costs one.
 * So a search costs one search plus one unit (for the durations), and a chart costs a single unit.
 */
class YouTube(private val http: Http, private val key: suspend () -> String) {
    private var spent: Pair<String, LocalDate>? = null

    private suspend fun get(path: String): JSONObject {
        val key = key().ifEmpty { throw YouTubeError("Pencarian lagu populer belum aktif di versi ini") }
        // Quota returns at midnight Pacific time. Asking again before that is useless.
        val today = LocalDate.now(ZoneId.of("America/Los_Angeles"))
        val search = path.startsWith("search")
        return try {
            http.youtube("https://www.googleapis.com/youtube/v3/$path", key, cacheOnly = search && spent == key to today)
        } catch (e: HttpError) {
            throw youtubeError(e.code, e.body).also { if (it.quota && search) spent = key to today }
        }
    }

    suspend fun load(ask: VideoAsk, page: String): VideoPage {
        val token = if (page.isEmpty()) "" else "&pageToken=${enc(page)}"
        return when (ask) {
            is VideoAsk.Trending -> get("videos?part=snippet,contentDetails,status&chart=mostPopular&videoCategoryId=10&regionCode=${enc(ask.region)}&maxResults=50$token")
                // Whole songs only: no shorts, no live radio, no hour-long mixes.
                .let { VideoPage(youtubeVideos(it).filter { v -> v.durationMs in 60_000..600_000 }, it.optString("nextPageToken")) }
            is VideoAsk.Search -> try { search(ask, token) } catch (e: YouTubeError) {
                if (!e.quota || page.isNotEmpty() || ask.kind == Kind.PLAYLISTS) throw e
                // Charts are not searches and go on working, so at least the songs of today can still be found.
                val words = plainQuery(ask.query).split(' ')
                listOf("ID", "KR", "US").flatMap { region -> attempt { load(VideoAsk.Trending(region), "").videos }.getOrDefault(emptyList()) }
                    .distinctBy { it.id }.filter { v -> words.all { it in "${v.title} ${v.channel}".lowercase() } }
                    .ifEmpty { throw e }.let { VideoPage(it, "") }
            }
        }
    }

    private suspend fun search(ask: VideoAsk.Search, token: String): VideoPage {
        // This phrase stands in the description of every cover-only recording.
        val query = plainQuery(ask.query)
        val words = if (ask.kind == Kind.SONGS) "$query \"provided to youtube by\"" else query
        val q = "search?part=snippet&maxResults=25&q=${enc(words)}$token"
        return if (ask.kind == Kind.PLAYLISTS) get("$q&type=playlist").let { VideoPage(youtubePlaylists(it), it.optString("nextPageToken")) }
        else {
            val found = get("$q&type=video&videoCategoryId=10&videoEmbeddable=true&videoSyndicated=true")
            val ids = found.optJSONArray("items").objects().mapNotNull { it.optJSONObject("id")?.optString("videoId") }.filter { it.isNotEmpty() }
            // Durations are not part of a search answer. YouTube's own order is kept.
            val details = if (ids.isEmpty()) emptyMap()
            else youtubeVideos(get("videos?part=snippet,contentDetails,status&id=${ids.joinToString(",")}")).associateBy { it.id }
            VideoPage(
                ids.mapNotNull(details::get).filter { it.durationMs !in 1..59_999 }.let { l -> if (ask.kind == Kind.SONGS) l.sortedByDescending { it.coverOnly } else l },
                found.optString("nextPageToken"),
            )
        }
    }

    /** At most 50 at once, for one unit. Videos that are gone or may not play here are missing from the answer. */
    suspend fun byId(ids: List<String>): List<Video> = youtubeVideos(get("videos?part=snippet,contentDetails,status&id=${enc(ids.joinToString(","))}"))
}

internal fun JSONObject.str(name: String) = if (isNull(name)) "" else optString(name)

private fun unescape(s: String) = s.replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

private fun JSONObject.thumbnail(): String =
    optJSONObject("thumbnails")?.let { t -> listOf("medium", "high", "default").firstNotNullOfOrNull { t.optJSONObject(it)?.str("url") } }.orEmpty()

/** Answers of videos.list, without the videos whose owner forbids playing them outside YouTube. */
fun youtubeVideos(json: JSONObject): List<Video> = json.optJSONArray("items").objects().mapNotNull {
    val s = it.optJSONObject("snippet") ?: return@mapNotNull null
    if (it.optJSONObject("status")?.optBoolean("embeddable", true) == false) return@mapNotNull null
    val length = it.optJSONObject("contentDetails")?.str("duration").orEmpty()
    Video(it.str("id"), s.str("title"), s.str("channelTitle"), s.thumbnail(), runCatching { Duration.parse(length).toMillis() }.getOrDefault(0))
}

/** Answers of search.list with type=playlist. */
fun youtubePlaylists(json: JSONObject): List<Video> = json.optJSONArray("items").objects().mapNotNull {
    val id = it.optJSONObject("id")?.str("playlistId").orEmpty().ifEmpty { return@mapNotNull null }
    val s = it.optJSONObject("snippet") ?: return@mapNotNull null
    Video(id, unescape(s.str("title")), unescape(s.str("channelTitle")), s.thumbnail(), playlist = true)
}

fun youtubeError(code: Int, body: String): YouTubeError {
    val error = try { JSONObject(body).optJSONObject("error") } catch (_: JSONException) { null }
    val reasons = error?.optJSONArray("errors").objects().map { it.str("reason") } + error?.optJSONArray("details").objects().map { it.str("reason") }
    fun any(vararg names: String) = names.any { it in reasons }
    return when {
        any("quotaExceeded", "dailyLimitExceeded", "RATE_LIMIT_EXCEEDED", "rateLimitExceeded") || code == 429 ->
            YouTubeError("Jatah pencarian lagu populer hari ini habis. Kembali tersedia sekitar pukul 15.00 WIB", quota = true)
        any("API_KEY_INVALID", "keyInvalid") -> YouTubeError("Kunci pencarian lagu populer tidak valid")
        any("accessNotConfigured", "SERVICE_DISABLED") -> YouTubeError("Kunci pencarian lagu populer belum diaktifkan pemiliknya")
        code == 403 -> YouTubeError("Kunci aplikasi ini tidak diizinkan mencari lagu populer")
        else -> YouTubeError("Lagu populer sedang bermasalah (kode $code)")
    }
}

private val videoLink = Regex("""(?:youtu\.be/|youtube\.com/(?:watch\?(?:.*&)?v=|embed/|shorts/|live/))([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])""")
private val playlistLink = Regex("""youtube\.com/playlist\?(?:.*&)?list=([A-Za-z0-9_-]{12,64})""")

fun youtubeLink(text: String): Video? =
    videoLink.find(text)?.let { Video(it.groupValues[1], "Video dari tautan", "", "") }
        ?: playlistLink.find(text)?.let { Video(it.groupValues[1], "Playlist dari tautan", "", "", playlist = true) }
