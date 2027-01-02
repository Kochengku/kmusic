package com.kmusic.app.data

import org.json.JSONObject
import java.text.Normalizer
import kotlin.math.abs

/** The record a song was released on: its real cover, and the 30 seconds its catalogue lets everyone hear. */
data class Release(val cover: String, val preview: String, val title: String = "", val artist: String = "", val durationMs: Long = 0)

/** One song in an answer of Deezer. */
fun release(song: JSONObject) = Release(
    song.optJSONObject("album")?.str("cover_xl").orEmpty(), song.str("preview"), song.str("title"), song.optJSONObject("artist")?.str("name").orEmpty(), song.optLong("duration") * 1000,
)

private val brackets = Regex("""[(\[【][^)\]】]*[)\]】]""")
private val noise = Regex("""\b(official|music video|video|audio|mv|m/v|lyrics?|lirik|visuali[sz]er|hd|4k)\b|\b(feat|ft)\b[^-]*""", RegexOption.IGNORE_CASE)
private val signs = Regex("""[^\p{L}\p{N}]+""")
private val foreign = Regex("[^a-z0-9 ]+") // Android 8 does not know \p{IsLatin}

private val accents = Regex("""\p{Mn}+""")

/** Only the words that name a song, so "ROSÉ - Song (Official Video)" and "Rose: song" can be compared. */
private fun bare(s: String) = Normalizer.normalize(Normalizer.normalize(s, Normalizer.Form.NFD).replace(accents, ""), Normalizer.Form.NFC).replace(brackets, " ").substringBefore(" | ").replace(noise, " ").replace(signs, " ").trim().lowercase()

/** What to ask a catalogue for, best first. Video titles often carry the artist already, and the channel may be a label. */
fun songAsks(track: Track): List<String> {
    val name = bare(track.title)
    val latin = name.replace(foreign, " ").replace(signs, " ").trim()
    return (if (" - " in track.title) listOf(name, latin) else listOf("$name ${bare(track.artist)}".trim(), name, latin)).filter { it.isNotEmpty() }.distinct()
}

/** Whether an answer is this song: its whole name and one word of its artist have to be in ours. */
fun Track.isSong(name: String, by: String): Boolean {
    val title = " ${bare(this.title)} "
    val wanted = bare(name.substringAfter(" - "))
    return wanted.isNotEmpty() && " $wanted " in title && bare(by).split(' ').any { it.isNotEmpty() && " $it " in "$title${bare(artist)} " }
}

/** Seconds between the length of another recording and ours. */
internal fun Track.off(seconds: Double) = abs(seconds - durationMs / 1000.0)

/** Picks from an answer of Deezer's open search. */
fun pickRelease(found: List<JSONObject>, track: Track): Release? =
    found.filter { track.isSong(it.str("title"), it.optJSONObject("artist")?.str("name").orEmpty()) }
        // The plain title comes before remixes and concerts.
        .minWithOrNull(compareBy({ it.str("title").length }, { track.off(it.optDouble("duration", 0.0)) }))
        ?.let(::release)

/** Whether its sound may be put under a picture: the user's own files and licences that allow adaptations. */
val Track.soundAllowed get() = source == Source.LOCAL || license.startsWith("CC") && "ND" !in license || license.contains("public domain", ignoreCase = true) || license.contains("domain publik", ignoreCase = true)

/** The same recording with a sound that may be used. Another length is another version, and its words would come at the wrong time. */
fun Track.canSoundLike(song: Track) = soundAllowed && durationMs > 0 && abs(durationMs - song.durationMs) < 3_000 && song.isSong(title, artist)
