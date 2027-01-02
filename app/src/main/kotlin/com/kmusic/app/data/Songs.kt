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

private val free = Regex("""\bCC(0|\b)""") // Audius writes "Attribution CC BY", the others "CC BY 4.0"

/** Whether its sound may be put under a picture: the user's own files and licences that allow adaptations. */
val Track.soundAllowed get() = source == Source.LOCAL || free.containsMatchIn(license) && "ND" !in license || license.contains("public domain", ignoreCase = true) || license.contains("domain publik", ignoreCase = true)

private val versions = Regex("""\b(live|konser|concert|remix|cover|karaoke|instrumental|acoustic|akustik|unplugged|demo|slowed|reverb|sped up|speed up|nightcore|mashup|medley|reprise)\b""")
private fun kinds(title: String) = versions.findAll(title.lowercase()).map { it.value }.toSet()

/**
 * How far the length of this recording is from [song], or null when its sound cannot stand in for it. A music video is often
 * longer than the record, so some difference is fine as long as both are the same kind of recording.
 */
fun Track.soundOff(song: Track): Long? {
    val name = title.replace('_', ' ')
    // A file without tags is only called "Artist - Song".
    if (!soundAllowed || durationMs <= 0 || !(song.isSong(name, artist) || " - " in name && song.isSong(name, name.substringBefore(" - ")))) return null
    val off = abs(durationMs - song.durationMs)
    return off.takeIf { it < SAME_LENGTH || it < 45_000 && kinds(name) == kinds(song.title) }
}

/** Below this the words of one recording come at the right time in the other as well. */
const val SAME_LENGTH = 3_000L
