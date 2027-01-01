package com.kmusic.app.data

import org.json.JSONObject
import java.util.Locale

/** One sung line. [at] counts milliseconds; -1 when nobody has timed the song yet. */
data class LyricLine(val at: Long, val text: String)

private val stamp = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

/** Notes such as [Chorus] or [ar:Name], which nobody sings. */
private val note = Regex("""\[[^\]]*]""")

val List<LyricLine>.timed get() = isNotEmpty() && first().at >= 0

/** Reads LRC, the usual format for timed lyrics, and plain text. A timed line without words is a pause. */
fun parseLyrics(text: String): List<LyricLine> {
    val lines = text.lines().flatMap { raw ->
        val times = stamp.findAll(raw).map { m ->
            val (min, sec, part) = m.destructured
            (min.toLong() * 60 + sec.toLong()) * 1000 + part.padEnd(3, '0').toLong()
        }.toList()
        val words = raw.replace(stamp, "").trim()
        if (times.isNotEmpty()) times.map { LyricLine(it, words) }
        else if (words.isEmpty() || note.matches(words)) emptyList() else listOf(LyricLine(-1, words))
    }
    return lines.filter { it.at >= 0 }.sortedBy { it.at }.ifEmpty { lines }
}

fun List<LyricLine>.toLrc() = joinToString("\n") { "[%02d:%02d.%02d]%s".format(Locale.ROOT, it.at / 60_000, it.at / 1000 % 60, it.at / 10 % 100, it.text) }

/** What is sung in one part of a timed song, counted from the start of that part. */
fun clipLines(song: List<LyricLine>, startMs: Long, lengthMs: Long): List<LyricLine> =
    song.drop(song.indexOfLast { it.at <= startMs }.coerceAtLeast(0)).takeWhile { it.at < startMs + lengthMs }
        .map { LyricLine((it.at - startMs).coerceAtLeast(0), it.text) }

/** Without times every line gets an equal share. */
fun spread(lines: List<String>, lengthMs: Long) = lines.mapIndexed { i, l -> LyricLine(i * lengthMs / lines.size, l) }

/** Times are used only when the recording is as long as ours; a music video with a longer intro gets the plain words. */
fun pickLyrics(found: List<JSONObject>, track: Track): String {
    fun JSONObject.off() = track.off(optDouble("duration", 0.0))
    val good = found.filter { track.isSong(it.str("trackName"), it.str("artistName")) }.sortedBy { it.off() }
    good.firstOrNull { it.off() <= 3 && it.str("syncedLyrics").isNotBlank() }?.let { return it.str("syncedLyrics") }
    return good.firstNotNullOfOrNull { f ->
        f.str("plainLyrics").ifBlank { parseLyrics(f.str("syncedLyrics")).joinToString("\n") { it.text } }.trim().ifEmpty { null }
    }.orEmpty()
}
