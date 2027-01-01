package com.kmusic.app.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.Player
import com.kmusic.app.data.Track
import com.kmusic.app.data.Video
import com.kmusic.app.data.toTrack
import kotlin.math.abs

private const val ENDED = 0
private const val PLAYING = 1
private const val PAUSED = 2
private const val BUFFERING = 3
const val HOLD = -1

/**
 * What YouTube's own player should play. The player itself belongs to the screen, because YouTube only allows it
 * to play where people can see it. This queue and the one of [PlaybackService] are never mixed.
 */
class Videos(private val say: (String) -> Unit, private val record: (Track) -> Unit) {
    var queue by mutableStateOf(emptyList<Video>()); private set
    var index by mutableIntStateOf(0); private set
    /** Whether the large page is open; otherwise the player sits in its small card. */
    var open by mutableStateOf(false)
    /** Whether Kmusic is Android's small floating window now. */
    var floating by mutableStateOf(false)
    /** Grows with every wish to load a video, also when it is the same one again. */
    var turn by mutableIntStateOf(0); private set
    var state by mutableIntStateOf(-1); private set
    var error by mutableIntStateOf(0); private set
    var positionMs by mutableIntStateOf(0); private set
    private var heardAt = 0L
    private var movedAt = 0L
    /** The song does not move on: an advertisement, a question or a fault, and those need the player itself. */
    private var stuck by mutableStateOf(false)
    /** The user's wish to see the video. */
    var bare by mutableStateOf(false)
    /** Where Studio wants the song to go on, or [HOLD]; the player on the screen fulfils it. */
    var wish by mutableStateOf<Int?>(null)
    var durationMs by mutableIntStateOf(0); private set
    var repeat by mutableIntStateOf(Player.REPEAT_MODE_OFF); private set
    private var skipped = 0
    private var noted = -1

    /** The player reports twice a second; between two reports the clock fills in. */
    val position get() = positionMs + if (state == PLAYING) ((System.nanoTime() - heardAt) / 1_000_000).coerceIn(0, 1000) else 0

    /** Whether the cover lies over the player. */
    val covered get() = !bare && !stuck && error == 0

    /** The player's own report, twice a second. */
    fun report(ms: Int, length: Int, clock: Long = System.nanoTime() / 1_000_000) {
        if (movedAt == 0L || ms != positionMs || state == PAUSED && ms > 0) movedAt = clock
        val known = now?.durationMs ?: 0
        // While an advertisement runs the length may be that of the advertisement.
        stuck = clock - movedAt > 5_000 || state == PLAYING && known > 0 && length > 0 && abs(length - known) > 5_000
        at(ms)
        durationMs = length
    }

    fun at(ms: Int) { positionMs = ms; heardAt = System.nanoTime() }

    val now: Video? get() = queue.getOrNull(index)
    val playing get() = state == PLAYING || state == BUFFERING
    val loading get() = error == 0 && !stuck && (state == -1 || state == BUFFERING)
    val hasNext get() = index < queue.lastIndex || repeat != Player.REPEAT_MODE_OFF

    fun play(list: List<Video>, video: Video) {
        val songs = list.filter { !it.playlist }.distinctBy { it.id }
        queue = if (songs.any { it.id == video.id }) songs else listOf(video)
        skipped = 0
        open = true
        to(queue.indexOfFirst { it.id == video.id })
    }

    fun to(i: Int) {
        if (i !in queue.indices) return
        index = i
        error = 0
        state = -1
        at(0)
        movedAt = 0
        stuck = false
        durationMs = 0
        turn++
    }

    fun next() = if (index < queue.lastIndex) to(index + 1) else if (repeat != Player.REPEAT_MODE_OFF) to(0) else Unit
    fun previous() = to((index - 1).coerceAtLeast(0))
    fun retry() = to(index)

    fun add(video: Video, next: Boolean) {
        if (now == null) return play(listOf(video), video)
        if (queue.any { it.id == video.id }) return
        queue = queue.toMutableList().apply { add(if (next) index + 1 else size, video) }
    }

    /** Another recording takes the place of the current one. */
    fun swap(video: Video) {
        queue = queue.toMutableList().apply { set(index, video) }
        retry()
    }

    /** Title and picture of a pasted link arrive after it started. */
    fun describe(video: Video) { queue = queue.map { if (it.id == video.id) video else it } }

    /** Mixes what is still to come; what was already played stays behind. */
    fun shuffle() { queue = queue.take(index + 1) + queue.drop(index + 1).shuffled() }

    fun cycleRepeat() {
        repeat = when (repeat) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun close() {
        queue = emptyList()
        open = false
        state = -1
    }

    fun onState(code: Int) {
        val video = now ?: return
        if (code == PLAYING) {
            if (noted != turn && !video.playlist) record(video.toTrack())
            noted = turn
            error = 0
            skipped = 0
        }
        state = code
        // A public playlist moves on inside YouTube's player.
        if (code == ENDED && !video.playlist) if (repeat == Player.REPEAT_MODE_ONE) retry() else next()
    }

    fun onError(code: Int) {
        // A song that may not play here does not stop the music: the next one takes over.
        if (code in setOf(100, 101, 150) && index < queue.lastIndex && skipped < 3) {
            skipped++
            say("${videoError(code)}. Memutar berikutnya")
            to(index + 1)
        } else {
            error = code
            state = -1
        }
    }
}

/** Codes of YouTube's player: 2 and 5 are faults, 100 is gone, 101 and 150 are refused outside YouTube (by the owner, or because YouTube wants a sign-in), 153 means it does not know the app. */
fun videoError(code: Int) = when (code) {
    100 -> "Video ini sudah dihapus atau dibuat privat"
    101, 150 -> "Lagu ini tidak bisa diputar di sini"
    else -> "Lagu ini gagal diputar (kode $code)"
}
