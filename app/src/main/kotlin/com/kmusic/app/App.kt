package com.kmusic.app

import kotlinx.coroutines.Job
import com.kmusic.app.player.Videos
import com.kmusic.app.data.Track
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.room.Room
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.request.crossfade
import com.kmusic.app.data.Http
import com.kmusic.app.data.Library
import com.kmusic.app.data.MusicDb
import com.kmusic.app.data.Prefs
import com.kmusic.app.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.Path.Companion.toOkioPath
import java.io.File

val Context.app: App get() = applicationContext as App

@OptIn(UnstableApi::class)
class App : Application(), SingletonImageLoader.Factory {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settings by lazy { Settings(this) }
    val library by lazy {
        Library(this, Http(this), Room.databaseBuilder(this, MusicDb::class.java, "music.db").build().dao(), settings)
    }

    /** Null until the first read from disk, so the screen never starts in the wrong theme. */
    val prefs: StateFlow<Prefs?> by lazy { settings.flow.stateIn(scope, SharingStarted.Eagerly, null) }

    /** Whether the main screen is on display; the island only shows when it is not. */
    val visible = MutableStateFlow(false)

    val videos = Videos({ messages.tryEmit(it) }) { scope.launch { library.dao.recordPlay(it, System.currentTimeMillis()) } }

    /** A song sent to the Studio by another screen. */
    val forStudio = MutableStateFlow<Track?>(null)

    /** When the music stops by itself, or null. [sleep] is the moment itself. */
    val sleepAt = MutableStateFlow<Long?>(null)
    val sleep = MutableSharedFlow<Unit>()
    private var sleeping: Job? = null

    fun sleepIn(minutes: Int?) {
        sleeping?.cancel()
        sleepAt.value = minutes?.let { System.currentTimeMillis() + it * 60_000L }
        if (minutes != null) sleeping = scope.launch {
            delay(minutes * 60_000L)
            sleep.emit(Unit)
            sleepAt.value = null
        }
    }

    /** A search asked for by another screen. */
    val ask = MutableStateFlow("")

    /** Short messages for the user, shown as a snackbar. */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)

    val lowRam by lazy { (getSystemService(ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice }

    val audioCache by lazy {
        SimpleCache(File(cacheDir, "audio"), LeastRecentlyUsedCacheEvictor(100L * 1024 * 1024), StandaloneDatabaseProvider(this))
    }

    override fun onCreate() {
        super.onCreate()
        prefs
        scope.launch {
            delay(5_000) // housekeeping must not slow the start
            withContext(Dispatchers.IO) {
                File(cacheDir, "studio").listFiles()?.forEach { it.delete() }
                library.http.size() // opening the YouTube cache removes answers of earlier weeks
            }
            library.dao.trimPlays()
            library.dao.prune()
            library.refreshVideos()
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, if (lowRam) 0.08 else 0.15).build() }
        .diskCache {
            DiskCache.Builder().directory(File(cacheDir, "images").toOkioPath()).maxSizeBytes(60L * 1024 * 1024).build()
        }
        .crossfade(180)
        .build()

    suspend fun cacheBytes(): Long = withContext(Dispatchers.IO) {
        audioCache.cacheSpace + library.http.size() + (SingletonImageLoader.get(this@App).diskCache?.size ?: 0)
    }

    suspend fun clearCache() = withContext(Dispatchers.IO) {
        audioCache.keys.toList().forEach { audioCache.removeResource(it) }
        library.http.clear()
        SingletonImageLoader.get(this@App).run { diskCache?.clear(); memoryCache?.clear() }
    }
}
