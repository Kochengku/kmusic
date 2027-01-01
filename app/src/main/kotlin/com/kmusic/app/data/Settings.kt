package com.kmusic.app.data

import androidx.datastore.preferences.core.longPreferencesKey
import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore("settings")

enum class ThemeMode(val label: String) { SYSTEM("Ikuti sistem"), LIGHT("Terang"), DARK("Gelap") }

data class Prefs(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val highQuality: Boolean = true,
    val skipSilence: Boolean = false,
    val louder: Boolean = true,
    val island: Boolean = false,
    val reduceMotion: Boolean = false,
    val batterySaver: Boolean = false,
    val disabled: Set<String> = emptySet(),
    val jamendoId: String = "",
    val youtubeKey: String = "",
    /** The user has accepted YouTube's terms; until then nothing is sent to YouTube. */
    val youtubeAgreed: Boolean = false,
    /** The first page has been answered. */
    val welcomed: Boolean = false,
    /** When the saved videos were last read anew. */
    val videosAt: Long = 0,
) {
    val calm get() = reduceMotion || batterySaver
    val streamHigh get() = highQuality && !batterySaver
}

class Settings(private val context: Context) {
    companion object {
        val THEME = stringPreferencesKey("theme")
        val HIGH_QUALITY = booleanPreferencesKey("high_quality")
        val SKIP_SILENCE = booleanPreferencesKey("skip_silence")
        val LOUDER = booleanPreferencesKey("louder")
        val ISLAND = booleanPreferencesKey("island")
        val REDUCE_MOTION = booleanPreferencesKey("reduce_motion")
        val BATTERY_SAVER = booleanPreferencesKey("battery_saver")
        val DISABLED = stringSetPreferencesKey("disabled_sources")
        val JAMENDO_ID = stringPreferencesKey("jamendo_id")
        val YOUTUBE_KEY = stringPreferencesKey("youtube_key")
        val YOUTUBE_AGREED = booleanPreferencesKey("youtube_agreed")
        val WELCOMED = booleanPreferencesKey("welcomed")
        val VIDEOS_AT = longPreferencesKey("videos_at")
    }

    val flow: Flow<Prefs> = context.store.data.map { p ->
        Prefs(
            theme = ThemeMode.entries.find { it.name == p[THEME] } ?: ThemeMode.SYSTEM,
            highQuality = p[HIGH_QUALITY] ?: true,
            skipSilence = p[SKIP_SILENCE] ?: false,
            louder = p[LOUDER] ?: true,
            island = p[ISLAND] ?: false,
            reduceMotion = p[REDUCE_MOTION] ?: false,
            batterySaver = p[BATTERY_SAVER] ?: false,
            disabled = p[DISABLED].orEmpty(),
            jamendoId = p[JAMENDO_ID].orEmpty(),
            youtubeKey = p[YOUTUBE_KEY].orEmpty(),
            youtubeAgreed = p[YOUTUBE_AGREED] ?: false,
            welcomed = p[WELCOMED] ?: false,
            videosAt = p[VIDEOS_AT] ?: 0,
        )
    }
        // DataStore holds a lock in its caller's thread during the first read. Started from the main thread,
        // that froze the app when PlaybackService waited there for the same settings.
        .flowOn(Dispatchers.IO)

    suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        context.store.edit { it[key] = value }
    }

    suspend fun setSource(source: Source, enabled: Boolean) {
        context.store.edit {
            val now = it[DISABLED].orEmpty()
            it[DISABLED] = if (enabled) now - source.name else now + source.name
        }
    }
}
