package com.kmusic.app.player

import com.kmusic.app.data.toVideo
import com.kmusic.app.data.Source
import com.kmusic.app.app
import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.kmusic.app.data.Track
import com.kmusic.app.data.isPlayableUrl
import kotlin.random.Random
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The screens' connection to [PlaybackService]. Open only while the app is on display. */
class PlayerLink(private val context: Context) {
    private val watcher = PlayerWatcher()
    val state = watcher.state
    private var pending: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private val connected = MutableStateFlow(false)
    val ready = connected.asStateFlow()

    fun connect() {
        if (pending != null) return
        val future = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync()
        pending = future
        future.addListener({
            if (pending === future && !future.isCancelled) runCatching { future.get() }.getOrNull()?.let {
                controller = it
                watcher.attach(it)
                connected.value = true
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun disconnect() {
        connected.value = false
        val old = pending
        pending = null
        controller = null
        old?.let(MediaController::releaseFuture)
    }

    val position: Long get() = controller?.currentPosition ?: 0

    private val videos = context.app.videos

    private inline fun use(block: MediaController.() -> Unit) { controller?.block() }

    /** Starts a list in its own order; songs without a playable address are left out. */
    fun play(tracks: List<Track>, index: Int = 0) {
        val wanted = tracks.getOrNull(index) ?: return
        if (wanted.source == Source.YOUTUBE) return videos.play(tracks.filter { it.source == Source.YOUTUBE }.map { it.toVideo() }, wanted.toVideo())
        controller?.run {
            val good = tracks.filter { isPlayableUrl(it.streamUrl) }
            if (good.isEmpty()) return
            shuffleModeEnabled = false
            setMediaItems(good.map { it.toMediaItem() }, good.indexOf(wanted).coerceAtLeast(0), 0)
            prepare()
            play()
        }
    }

    fun shuffle(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val first = Random.nextInt(tracks.size)
        if (tracks[first].source == Source.YOUTUBE) return play(listOf(tracks[first]) + (tracks - tracks[first]).shuffled())
        play(tracks, first)
        use { shuffleModeEnabled = true }
    }

    fun playNext(track: Track) = insert(track, next = true)
    fun enqueue(track: Track) = insert(track, next = false)

    private fun insert(track: Track, next: Boolean) {
        if (track.source == Source.YOUTUBE) return videos.add(track.toVideo(), next)
        controller?.run {
            if (!isPlayableUrl(track.streamUrl)) return
            if (mediaItemCount == 0) return play(listOf(track))
            addMediaItem(if (next) currentMediaItemIndex + 1 else mediaItemCount, track.toMediaItem())
        }
    }

    fun toggle() = use { toggle() }
    fun pause() = use { pause() }
    fun next() = use { seekToNext(); if (playbackState == Player.STATE_IDLE) prepare() }
    fun previous() = use { seekToPrevious(); if (playbackState == Player.STATE_IDLE) prepare() }
    fun seek(ms: Long) = use { seekTo(ms) }
    fun jump(index: Int) = use { seekToDefaultPosition(index); if (playbackState == Player.STATE_IDLE) prepare(); play() }
    fun move(from: Int, to: Int) = use { if (to in 0 until mediaItemCount) moveMediaItem(from, to) }
    fun remove(index: Int) = use { removeMediaItem(index) }
    fun clear() = use { pause(); stop(); clearMediaItems() }
    fun toggleShuffle() = use { shuffleModeEnabled = !shuffleModeEnabled }
    fun cycleRepeat() = use {
        repeatMode = when (repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }
}
