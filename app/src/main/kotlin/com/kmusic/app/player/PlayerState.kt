package com.kmusic.app.player

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import com.kmusic.app.data.Track
import com.kmusic.app.data.isPlayableUrl
import kotlinx.coroutines.flow.MutableStateFlow

private const val TRACK = "track"

/** The whole track travels inside the item, so the player and the screens need no shared lookup table. */
fun Track.toMediaItem(high: Boolean = true): MediaItem {
    val url = if (high || lowUrl.isEmpty()) streamUrl else lowUrl
    require(isPlayableUrl(url)) { "Alamat audio tidak aman" }
    return MediaItem.Builder()
        .setMediaId(key)
        .setUri(url)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title).setArtist(artist).setAlbumTitle(album.ifEmpty { null })
                .setArtworkUri(artwork.ifEmpty { null }?.let(Uri::parse))
                .setIsPlayable(true).setIsBrowsable(false)
                .setExtras(Bundle().apply { putString(TRACK, toJson()) })
                .build(),
        )
        .build()
}

fun MediaItem.trackOrNull(): Track? =
    mediaMetadata.extras?.getString(TRACK)?.let { runCatching { Track.fromJson(it) }.getOrNull() }

data class PlayerState(
    val track: Track? = null,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val durationMs: Long = 0,
    val queue: List<Track> = emptyList(),
    val index: Int = 0,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val failed: Boolean = false,
)

/** Turns player events into one state value. Used by the screens (controller) and the island (player). */
class PlayerWatcher : Player.Listener {
    val state = MutableStateFlow(PlayerState())
    private var queue = emptyList<Track>()

    fun attach(player: Player) {
        player.addListener(this)
        readQueue(player)
        publish(player)
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (events.contains(Player.EVENT_TIMELINE_CHANGED)) readQueue(player)
        publish(player)
    }

    private fun readQueue(player: Player) {
        val known = queue.associateBy { it.key }
        queue = (0 until player.mediaItemCount).mapNotNull {
            val item = player.getMediaItemAt(it)
            known[item.mediaId] ?: item.trackOrNull()
        }
    }

    private fun publish(player: Player) {
        val active = player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING
        val track = queue.getOrNull(player.currentMediaItemIndex)
        state.value = PlayerState(
            track = track,
            playing = player.playWhenReady && active,
            buffering = player.playWhenReady && player.playbackState == Player.STATE_BUFFERING,
            durationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: track?.durationMs ?: 0,
            queue = queue,
            index = player.currentMediaItemIndex,
            shuffle = player.shuffleModeEnabled,
            repeat = player.repeatMode,
            failed = player.playerError != null,
        )
    }
}

/** Play or pause from any state: a restored, failed or finished player needs a push first. */
fun Player.toggle() {
    if (playWhenReady && (playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING)) return pause()
    if (playbackState == Player.STATE_IDLE) prepare()
    if (playbackState == Player.STATE_ENDED) seekToDefaultPosition(currentMediaItemIndex)
    play()
}
