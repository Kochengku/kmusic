package com.kmusic.app.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.PowerManager
import android.util.AtomicFile
import android.util.Log
import androidx.annotation.OptIn
import android.media.AudioManager
import android.media.audiofx.LoudnessEnhancer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaButtonReceiver
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.kmusic.app.MainActivity
import com.kmusic.app.R
import com.kmusic.app.app
import com.kmusic.app.data.Prefs
import com.kmusic.app.data.Track
import com.kmusic.app.data.USER_AGENT
import com.kmusic.app.data.attempt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InterruptedIOException

private fun queueFile(context: Context) = File(context.filesDir, "queue.json")

/** A headset button may only wake the service when there is a queue to play; an idle foreground start is a crash. */
@OptIn(UnstableApi::class)
class HeadsetReceiver : MediaButtonReceiver() {
    override fun shouldStartForegroundService(context: Context, intent: Intent) = queueFile(context).exists()
}

/** Owns the player. Keeps running with the screen off and shows the system media controls. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val writer = Dispatchers.IO.limitedParallelism(1)
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaSession
    private lateinit var island: Island
    private val file by lazy { AtomicFile(queueFile(this)) }
    private var failures = 0
    /** Of the last error, shown so that a user can tell us. */
    private var code = 0
    private var recovery: Job? = null
    private var history: Job? = null
    private var recorded: MediaItem? = null
    private var reloaded: MediaItem? = null

    private lateinit var startPrefs: Prefs
    private val high get() = (app.prefs.value ?: startPrefs).streamHigh

    override fun onCreate() {
        super.onCreate()
        // A headset button can start us before the settings are read, and data saving must hold from the first song.
        startPrefs = runBlocking { app.settings.flow.first() }
        val web = CacheDataSource.Factory()
            .setCache(app.audioCache)
            .setUpstreamDataSourceFactory(
                DefaultHttpDataSource.Factory().setUserAgent(USER_AGENT).setConnectTimeoutMs(12_000).setReadTimeoutMs(15_000)
                    .let { http -> DataSource.Factory { PatientHttp(http.createDataSource()) } },
            )
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        player = ExoPlayer.Builder(this)
            // Local files go straight to the disk; only web audio passes through the cache.
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(this, web)))
            .setLoadControl(
                DefaultLoadControl.Builder().setBufferDurationsMs(20_000, 60_000, 1_500, 3_000)
                    .setTargetBufferBytes(4 * 1024 * 1024).build(),
            )
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        readSaved()?.let { saved ->
            player.setMediaItems(saved.mediaItems, saved.startIndex, saved.startPositionMs)
            if (player.shuffleModeEnabled) shuffleFromCurrent()
        }
        player.audioSessionId = getSystemService(AudioManager::class.java).generateAudioSessionId()
        player.addListener(listener)

        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player).setCallback(callback).setSessionActivity(open).build()
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.ic_notification) },
        )
        island = Island(this, player, scope)

        scope.launch {
            app.prefs.filterNotNull().map { it.skipSilence }.distinctUntilChanged().collect { player.skipSilenceEnabled = it }
        }
        scope.launch {
            var effect: LoudnessEnhancer? = null
            try {
                app.prefs.filterNotNull().map { it.louder }.distinctUntilChanged().collect { on ->
                    effect?.release()
                    effect = if (on) louder(player.audioSessionId) else null
                }
            } finally { effect?.release() }
        }
        scope.launch { app.sleep.collect { player.pause() } }
        scope.launch {
            while (true) {
                delay(15_000)
                if (player.isPlaying) save()
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = session

    override fun onDestroy() {
        save()
        island.release()
        scope.cancel()
        session.release()
        player.release()
        super.onDestroy()
    }

    private val callback = object : MediaSession.Callback {
        /** Addresses never cross the process border, so they are filled in, and checked, here. */
        override fun onAddMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> = Futures.immediateFuture(
            mediaItems.mapNotNull { item -> item.trackOrNull()?.let { runCatching { it.toMediaItem(high) }.getOrNull() } },
        )

        override fun onPlaybackResumption(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
            readSaved()?.let { Futures.immediateFuture(it) }
                ?: Futures.immediateFailedFuture(UnsupportedOperationException("Belum ada antrean"))
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED,
                )
            ) save()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            recovery?.cancel()
            recorded = null
            code = 0
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            history?.cancel()
            if (!isPlaying) return
            failures = 0
            history = scope.launch {
                var rendered = player.renderedAudio()
                delay(5_000) // skipped songs do not belong in the history
                while (true) {
                    val item = player.currentMediaItem
                    if (player.renderedAudio() == rendered) {
                        playsSilently()
                        return@launch
                    }
                    rendered = player.renderedAudio()
                    if (item != null && item != recorded) {
                        recorded = item
                        item.trackOrNull()?.let { app.library.dao.recordPlay(it, System.currentTimeMillis()) }
                    }
                    delay(5_000)
                }
            }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (shuffleModeEnabled) shuffleFromCurrent()
        }

        private fun ExoPlayer.renderedAudio() = audioDecoderCounters?.apply { ensureUpdated() }?.renderedOutputBufferCount ?: 0

        /**
         * When the network fails while Media3 1.11 jumps through a file, it can take the song for fully loaded
         * and let the clock run without sound. Load it once more, then treat it as broken.
         */
        private fun playsSilently() {
            val item = player.currentMediaItem ?: return
            Log.w("Kmusic", "no sound at ${player.currentPosition} ms, reloaded before: ${item == reloaded}")
            if (item == reloaded) {
                item.trackOrNull()?.let { track -> recovery = scope.launch { recover(track) } }
                return
            }
            reloaded = item
            val from = if (player.currentPosition < 10_000) 0 else player.currentPosition
            player.stop()
            player.seekTo(from)
            player.prepare()
        }

        /** Without a usable audio track the player would run on in silence and report no error. */
        override fun onTracksChanged(tracks: Tracks) {
            if (tracks.isEmpty || tracks.isTypeSelected(C.TRACK_TYPE_AUDIO)) return
            val track = player.currentMediaItem?.trackOrNull() ?: return
            Log.w("Kmusic", "no playable audio: " + tracks.groups.joinToString { "${it.getTrackFormat(0)} support ${it.getTrackSupport(0)}" })
            recovery?.cancel()
            recovery = scope.launch { recover(track) }
        }

        override fun onPlayerError(error: PlaybackException) {
            val track = player.currentMediaItem?.trackOrNull() ?: return
            code = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode ?: error.errorCode
            Log.w("Kmusic", "${track.source} failed: ${error.errorCodeName} ${error.cause}")
            if (!online() && track.streamUrl.startsWith("https")) {
                app.messages.tryEmit("Koneksi terputus. Tekan putar untuk mencoba lagi")
                return
            }
            recovery?.cancel()
            recovery = scope.launch { recover(track) }
        }
    }

    /** A dead stream is replaced by the same song from another source; if there is none, the next song plays. */
    private suspend fun recover(track: Track) {
        failures++
        // The player lets go of its own wake lock on an error; keep the phone awake for the search.
        val awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kmusic:fallback")
        awake.acquire(15_000)
        try {
            replaceOrSkip(track)
        } finally {
            if (awake.isHeld) awake.release()
        }
    }

    private suspend fun replaceOrSkip(track: Track) {
        val other = if (failures <= 3) attempt { app.library.findAlternative(track) }.getOrNull() else null
        val item = other?.let { runCatching { it.toMediaItem(high) }.getOrNull() }
        // The queue may have been changed during the search.
        val index = player.currentMediaItemIndex
        if (player.currentMediaItem?.mediaId != track.key) return
        when {
            item != null -> {
                app.messages.tryEmit("${track.source.label} bermasalah, diputar dari ${other.source.label}")
                player.replaceMediaItem(index, item)
                player.seekTo(index, 0)
            }
            failures <= 3 && player.hasNextMediaItem() -> {
                app.messages.tryEmit("\"${track.title}\" tidak bisa diputar, lanjut ke lagu berikutnya")
                player.seekToNextMediaItem()
            }
            else -> {
                player.pause()
                app.messages.tryEmit("${track.source.label} tidak mengirim lagunya" + if (code == 0) "" else " (kode $code)")
                return
            }
        }
        player.prepare()
        player.play()
    }

    private fun online(): Boolean = getSystemService(ConnectivityManager::class.java)
        .run { getNetworkCapabilities(activeNetwork) }?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

    /** Puts the current song at the head of the shuffled order; otherwise those shuffled before it would never play. */
    private fun shuffleFromCurrent() {
        if (player.mediaItemCount < 2) return
        val now = player.currentMediaItemIndex
        val order = intArrayOf(now) + (0 until player.mediaItemCount).filter { it != now }.shuffled()
        player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order, System.nanoTime()))
    }

    private fun save() {
        val tracks = (0 until player.mediaItemCount).mapNotNull {
            player.getMediaItemAt(it).mediaMetadata.extras?.getString("track")
        }
        val json = JSONObject().put("index", player.currentMediaItemIndex).put("position", player.currentPosition)
            .put("shuffle", player.shuffleModeEnabled).put("repeat", player.repeatMode).put("tracks", JSONArray(tracks))
        app.scope.launch(writer) {
            if (tracks.isEmpty()) return@launch file.delete()
            var out: FileOutputStream? = null
            try {
                out = file.startWrite()
                out.write(json.toString().toByteArray())
                file.finishWrite(out)
            } catch (_: IOException) {
                file.failWrite(out)
            }
        }
    }

    private fun readSaved(): MediaSession.MediaItemsWithStartPosition? = runCatching {
        val json = JSONObject(file.readFully().decodeToString())
        val tracks = json.getJSONArray("tracks")
        val items = (0 until tracks.length()).map { Track.fromJson(tracks.getString(it)).toMediaItem(high) }
        if (items.isEmpty()) return null
        player.shuffleModeEnabled = json.optBoolean("shuffle")
        player.repeatMode = json.optInt("repeat")
        MediaSession.MediaItemsWithStartPosition(items, json.getInt("index").coerceIn(items.indices), json.getLong("position"))
    }.getOrNull()
}

/** Waits as long as a server asks for (429 or 503) and repeats the same request, at most three times. */
@OptIn(UnstableApi::class)
private class PatientHttp(private val http: HttpDataSource) : HttpDataSource by http {
    override fun open(dataSpec: DataSpec): Long {
        repeat(3) {
            try {
                return http.open(dataSpec)
            } catch (e: HttpDataSource.InvalidResponseCodeException) {
                if (e.responseCode != 429 && e.responseCode != 503) throw e
                // The status line sits in this map under a null name.
                @Suppress("UNCHECKED_CAST")
                val headers = e.headerFields as Map<String?, List<String>>
                val asked = headers.entries.firstOrNull { it.key.equals("Retry-After", ignoreCase = true) }
                val seconds = asked?.value?.firstOrNull()?.toLongOrNull()?.coerceIn(1, 5) ?: 2
                Log.w("Kmusic", "${dataSpec.uri.host} asks to wait $seconds s (${e.responseCode})")
                try {
                    Thread.sleep(seconds * 1000)
                } catch (_: InterruptedException) {
                    throw InterruptedIOException()
                }
            }
        }
        return http.open(dataSpec)
    }
}
