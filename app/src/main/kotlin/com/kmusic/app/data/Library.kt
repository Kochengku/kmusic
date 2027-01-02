package com.kmusic.app.data

import java.util.UUID
import java.io.File
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Log
import com.kmusic.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The one place the screens and the player ask for music. */
class Library(private val context: Context, val http: Http, val dao: MusicDao, private val settings: Settings) {
    val audius = Audius(http)
    val archive = Archive(http)
    val jamendo = Jamendo(http) { BuildConfig.JAMENDO_ID.ifEmpty { settings.flow.first().jamendoId } }
    val youtube = YouTube(http) { BuildConfig.YOUTUBE_KEY.ifEmpty { settings.flow.first().youtubeKey } }
    private val sources: Map<Source, MusicSource> = mapOf(
        Source.AUDIUS to audius, Source.ARCHIVE to archive, Source.COMMONS to Commons(http),
        Source.JAMENDO to jamendo, Source.OPENVERSE to Openverse(http),
    )

    /** Sources a search goes to. Jamendo joins when the app or the user has a Client ID. */
    fun searchable(prefs: Prefs): List<Source> = sources.keys.filter {
        it.name !in prefs.disabled && (it != Source.JAMENDO || prefs.jamendoId.isNotEmpty() || BuildConfig.JAMENDO_ID.isNotEmpty())
    }

    suspend fun search(source: Source, query: String, page: Int): Found = sources.getValue(source).search(query, page)
    suspend fun albumTracks(source: Source, id: String): List<Track> = sources[source]?.albumTracks(id).orEmpty()
    suspend fun artist(source: Source, id: String, name: String): Found =
        sources[source]?.let { if (id.isEmpty()) it.search(name, 0) else it.artist(id, name) } ?: Found()

    private fun lyricsFile(track: Track) = File(context.filesDir, "lyrics").resolve(UUID.nameUUIDFromBytes(track.key.toByteArray()).toString())

    /** The user's own text comes first, then what the artist published, then the open collection of LRCLIB. */
    suspend fun lyrics(track: Track): String = withContext(Dispatchers.IO) { lyricsFile(track).takeIf { it.exists() }?.readText() }
        ?: (if (track.source == Source.JAMENDO) jamendo.lyrics(track.key.substringAfter(':')) else "").ifEmpty { shared(track) }

    /** Songs from the phone are left out: their names stay on the phone. */
    private suspend fun shared(track: Track): String = if (track.source == Source.LOCAL) "" else songAsks(track).firstNotNullOfOrNull { ask ->
        pickLyrics(http.json("https://lrclib.net/api/search?q=${enc(ask)}").optJSONArray("items").objects(), track).ifEmpty { null }
    }.orEmpty()

    /** Popular songs arrive as videos; this finds the record behind one. */
    suspend fun release(track: Track): Release? = if (track.source != Source.YOUTUBE) null else songAsks(track).firstNotNullOfOrNull { ask ->
        pickRelease(http.json("https://api.deezer.com/search?limit=15&q=${enc(ask)}").optJSONArray("data").objects(), track)
    }

    /** Songs with their real covers, for designs that show several albums. */
    suspend fun albums(query: String): List<Release> =
        http.json("https://api.deezer.com/search?limit=40&q=${enc(query)}").optJSONArray("data").objects().map(::release).filter { it.cover.isNotEmpty() }.distinctBy { it.title to it.artist }

    suspend fun saveLyrics(track: Track, text: String): Unit = withContext(Dispatchers.IO) {
        lyricsFile(track).run { if (text.isBlank()) delete() else { parentFile?.mkdirs(); writeText(text.take(20_000)) } }
    }

    /** The same song from another source, for when the current one stops working. */
    suspend fun findAlternative(track: Track): Track? = coroutineScope {
        if (track.source == Source.LOCAL) return@coroutineScope null
        elsewhere(track, "${track.title} ${track.artist}").firstOrNull { it.matchKey() == track.matchKey() }
    }

    /** Try each match until one actually decodes. Local file names stay on the phone. */
    suspend fun soundFor(track: Track, usable: suspend (Track) -> Boolean): Track? {
        val tried = mutableSetOf(track.key)
        suspend fun match(candidates: List<Track>, song: Track): Track? {
            for (candidate in candidates) {
                if (candidate.canSoundLike(song) && tried.add(candidate.key) && usable(candidate)) return candidate
            }
            return null
        }
        val local = dao.local().first()
        match(local, track)?.let { return it }
        if (track.source == Source.LOCAL) return null
        val record = attempt { release(track) }.getOrNull()
        val song = if (record != null && record.durationMs > 0) track.copy(
            title = record.title, artist = record.artist, durationMs = record.durationMs,
        ) else track
        if (song != track) match(local, song)?.let { return it }
        for (ask in (songAsks(song) + songAsks(track)).distinct().take(3)) {
            val hits = elsewhere(track, ask, forVideo = true)
            match(hits, song)?.let { return it }
            if (song != track) match(hits, track)?.let { return it }
        }
        return null
    }

    private suspend fun elsewhere(track: Track, ask: String, forVideo: Boolean = false): List<Track> = coroutineScope {
        // Openverse is left out: its few daily searches belong to the user.
        val sources = searchable(settings.flow.first()) - Source.OPENVERSE
        val others = if (forVideo) sources - Source.AUDIUS else sources - track.source
        others.map { source ->
            async { withTimeoutOrNull(10_000) { attempt { search(source, ask, 0).tracks }.getOrNull() }.orEmpty() }
        }.awaitAll().flatten()
    }

    suspend fun toggleLike(track: Track, liked: Boolean) {
        if (liked) dao.unlike(track.key) else {
            dao.save(track)
            dao.like(Like(track.key, System.currentTimeMillis()))
        }
    }

    suspend fun addToPlaylist(id: Long, tracks: List<Track>) {
        dao.save(tracks)
        val now = System.currentTimeMillis()
        tracks.forEachIndexed { i, t -> dao.addToPlaylist(PlaylistTrack(id, t.key, now + i)) }
    }

    /** Files come from the system picker, so no storage permission is needed. Returns how many were read. */
    suspend fun importFiles(uris: List<Uri>): Int = withContext(Dispatchers.IO) {
        // Android remembers a limited number of picked files and silently forgets the oldest beyond it.
        val room = (if (Build.VERSION.SDK_INT >= 30) 500 else 120) - context.contentResolver.persistedUriPermissions.size
        val tracks = uris.take(room.coerceAtLeast(0)).mapNotNull { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                val fileName = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty().substringBeforeLast('.')
                val meta = MediaMetadataRetriever()
                try {
                    meta.setDataSource(context, uri)
                    fun read(key: Int) = meta.extractMetadata(key)?.trim().orEmpty()
                    Track(
                        key = "LOCAL:$uri", source = Source.LOCAL, streamUrl = uri.toString(),
                        title = read(MediaMetadataRetriever.METADATA_KEY_TITLE).ifEmpty { fileName.ifEmpty { "Tanpa judul" } },
                        artist = read(MediaMetadataRetriever.METADATA_KEY_ARTIST).ifEmpty { "Artis tidak diketahui" },
                        album = read(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                        durationMs = read(MediaMetadataRetriever.METADATA_KEY_DURATION).toLongOrNull() ?: 0,
                        license = "File milikmu",
                    )
                } finally {
                    meta.release()
                }
            }.getOrNull()
        }
        dao.save(tracks)
        tracks.size
    }

    /** YouTube lets its data be kept for 30 days. Titles and pictures of saved videos are read anew before that. */
    suspend fun refreshVideos() {
        val prefs = settings.flow.first()
        val now = System.currentTimeMillis()
        if (!prefs.youtubeAgreed || now - prefs.videosAt < 20 * 86_400_000L) return
        dao.videoKeys().chunked(50).forEach { keys ->
            val fresh = attempt { youtube.byId(keys.map { it.substringAfter(':') }) }.getOrElse { return }.map { it.toTrack() }
            dao.save(fresh)
            (keys - fresh.map { it.key }.toSet()).forEach { dao.unlike(it); dao.deleteTrack(it) }
        }
        settings.set(Settings.VIDEOS_AT, now)
    }

    suspend fun removeLocal(track: Track) {
        runCatching {
            context.contentResolver.releasePersistableUriPermission(Uri.parse(track.streamUrl), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        dao.unlike(track.key)
        dao.deleteTrack(track.key)
    }
}

/** runCatching that does not swallow coroutine cancellation. */
inline fun <T> attempt(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Log.w("Kmusic", "$e ${(e as? HttpError)?.body?.replace(Regex("(?s)<style.*?</style>|<[^>]*>|\\s+"), " ")?.take(600).orEmpty()}")
    Result.failure(e)
}

fun Throwable.userMessage(): String = when (this) {
    is HttpError -> if (code == 403 || code == 429) "Sumber sedang membatasi permintaan. Coba lagi nanti" else "Sumber sedang bermasalah (kode $code)"
    is java.net.UnknownHostException, is java.net.ConnectException -> "Tidak ada koneksi internet"
    is java.io.InterruptedIOException -> "Koneksi terlalu lambat"
    else -> message ?: "Gagal memuat"
}
