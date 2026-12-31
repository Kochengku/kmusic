package com.kmusic.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import org.json.JSONObject

enum class Source(val label: String, val about: String) {
    AUDIUS("Audius", "Musik independen dari seluruh dunia"),
    ARCHIVE("Internet Archive", "Netlabel berlisensi Creative Commons, termasuk dari Indonesia"),
    COMMONS("Wikimedia Commons", "Rekaman domain publik dan Creative Commons"),
    OPENVERSE("Openverse", "Katalog Jamendo dan Creative Commons, maksimal 10 pencarian baru per hari"),
    JAMENDO("Jamendo", "Lagu utuh dari musisi independen"),
    YOUTUBE("Lagu populer", "Lagu dan video terkenal di pemutar resminya, selama terlihat di layar"),
    LOCAL("File lokal", "Lagu di HP yang kamu pilih sendiri"),
}

@Entity(tableName = "tracks")
data class Track(
    @PrimaryKey val key: String,
    val source: Source,
    val title: String,
    val artist: String,
    val streamUrl: String,
    /** Smaller file for data saving; empty when the source has only one. */
    val lowUrl: String = "",
    val artistId: String = "",
    val album: String = "",
    val albumId: String = "",
    val artwork: String = "",
    val durationMs: Long = 0,
    val license: String = "",
    val pageUrl: String = "",
    val genre: String = "",
    val bpm: Float = 0f,
) {
    fun toJson(): String = JSONObject()
        .put("key", key).put("source", source.name).put("title", title).put("artist", artist)
        .put("streamUrl", streamUrl).put("lowUrl", lowUrl).put("artistId", artistId)
        .put("album", album).put("albumId", albumId).put("artwork", artwork)
        .put("durationMs", durationMs).put("license", license).put("pageUrl", pageUrl)
        .put("genre", genre).put("bpm", bpm.toDouble()).toString()

    companion object {
        fun fromJson(json: String): Track = JSONObject(json).run {
            Track(
                key = getString("key"), source = Source.valueOf(getString("source")),
                title = getString("title"), artist = getString("artist"),
                streamUrl = getString("streamUrl"), lowUrl = optString("lowUrl"),
                artistId = optString("artistId"), album = optString("album"),
                albumId = optString("albumId"), artwork = optString("artwork"),
                durationMs = optLong("durationMs"), license = optString("license"),
                pageUrl = optString("pageUrl"), genre = optString("genre"),
                bpm = optDouble("bpm", 0.0).toFloat(),
            )
        }
    }
}

/** An album or a playlist published by a source. */
data class Album(
    val source: Source, val id: String, val title: String, val subtitle: String, val artwork: String,
)

data class Artist(val source: Source, val id: String, val name: String, val artwork: String)

data class Found(
    val tracks: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
)

/** Only encrypted streams and files the user picked may reach the player. */
fun isPlayableUrl(url: String): Boolean =
    url.startsWith("content://") || (url.startsWith("https://") && url.length > 12 && ' ' !in url)

private val noise = Regex("""[^\p{L}\p{N}]+""")

/** Same song on two sources gives the same text. "(Remix)" and "(Live)" count: those are other recordings. */
fun Track.matchKey(): String =
    listOf(title, artist).joinToString("|") { it.lowercase().replace(noise, " ").trim() }

/** Takes turns between sources so one of them cannot fill the first screen; repeats are dropped. */
fun mergeResults(perSource: Collection<List<Track>>): List<Track> {
    val out = LinkedHashMap<String, Track>()
    for (i in 0 until (perSource.maxOfOrNull { it.size } ?: 0))
        for (list in perSource) list.getOrNull(i)?.let { out.putIfAbsent(it.matchKey(), it) }
    return out.values.toList()
}

fun formatDuration(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}
