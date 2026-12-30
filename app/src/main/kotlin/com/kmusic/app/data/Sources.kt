package com.kmusic.app.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.io.IOException
import java.net.URLEncoder

const val PAGE = 20

fun enc(text: String): String = URLEncoder.encode(text, "UTF-8")

interface MusicSource {
    suspend fun search(query: String, page: Int): Found
    suspend fun albumTracks(id: String): List<Track> = emptyList()
    suspend fun artist(id: String, name: String): Found = search(name, 0)
}

class Audius(private val http: Http) : MusicSource {
    private suspend fun get(path: String) = http.json(
        "https://api.audius.co/v1/$path${if ('?' in path) '&' else '?'}app_name=Kmusic",
    ).optJSONArray("data")

    override suspend fun search(query: String, page: Int): Found = coroutineScope {
        val q = enc(query)
        val tracks = async { audiusTracks(get("tracks/search?query=$q&limit=$PAGE&offset=${page * PAGE}")) }
        if (page > 0) return@coroutineScope Found(tracks.await())
        val albums = async { runCatching { audiusAlbums(get("playlists/search?query=$q&limit=8")) }.getOrDefault(emptyList()) }
        val artists = async { runCatching { audiusArtists(get("users/search?query=$q&limit=8")) }.getOrDefault(emptyList()) }
        Found(tracks.await(), albums.await(), artists.await())
    }

    override suspend fun albumTracks(id: String) = audiusTracks(get("playlists/${enc(id)}/tracks"))

    override suspend fun artist(id: String, name: String): Found = coroutineScope {
        val tracks = async { audiusTracks(get("users/${enc(id)}/tracks?limit=50&sort=plays")) }
        val albums = async { runCatching { audiusAlbums(get("users/${enc(id)}/albums?limit=20")) }.getOrDefault(emptyList()) }
        Found(tracks.await(), albums.await())
    }

    suspend fun trending(genre: String = "", limit: Int = PAGE) =
        audiusTracks(get("tracks/trending?time=week&limit=$limit" + if (genre.isEmpty()) "" else "&genre=${enc(genre)}"))

    suspend fun underground() = audiusTracks(get("tracks/trending/underground?limit=$PAGE"))

    /** Newest uploads. Mixes over 12 minutes and tracks without a cover are left out. */
    suspend fun latest() = audiusTracks(get("tracks/latest?limit=40"))
        .filter { it.artwork.isNotEmpty() && it.durationMs in 60_000..720_000 }.take(PAGE)

    suspend fun topArtists() = audiusArtists(get("users/top?limit=12"))
    suspend fun trendingPlaylists() = audiusAlbums(get("playlists/trending?limit=8"))
}

/**
 * Only netlabel releases with a Creative Commons licence are asked for: the open upload
 * area also holds commercial songs that nobody had the right to share.
 */
class Archive(private val http: Http) : MusicSource {
    private suspend fun items(query: String, sort: String, page: Int = 0, rows: Int = 12) = archiveAlbums(
        http.json(
            "https://archive.org/advancedsearch.php?output=json&fl[]=identifier&fl[]=title&fl[]=creator" +
                "&rows=$rows&page=${page + 1}&sort[]=${enc(sort)}&q=" +
                enc("collection:netlabels AND licenseurl:*creativecommons* AND ($query)"),
        ),
    )

    override suspend fun search(query: String, page: Int): Found = coroutineScope {
        val words = query.split(Regex("""[^\p{L}\p{N}]+""")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return@coroutineScope Found()
        val albums = items(words.joinToString(" AND "), "downloads desc", page)
        // Items are whole releases. Songs come from the first few; the rest stay one tap away as albums.
        val tracks = albums.take(5).map { album ->
            async {
                val all = runCatching { albumTracks(album.id) }.getOrDefault(emptyList())
                val hits = all.filter { t -> words.any { it.length > 2 && t.title.contains(it, true) } }
                (hits.ifEmpty { all }).take(3)
            }
        }.awaitAll()
        Found(mergeResults(tracks), albums)
    }

    override suspend fun albumTracks(id: String) = archiveTracks(http.json("https://archive.org/metadata/${enc(id)}"))

    override suspend fun artist(id: String, name: String): Found {
        val albums = items("creator:\"${name.replace("\"", "")}\"", "downloads desc", rows = 30)
        return Found(albums.firstOrNull()?.let { albumTracks(it.id) }.orEmpty(), albums)
    }

    private val indonesia = "indonesia OR collection:yesnowave"
    suspend fun trendingIndonesia() = items(indonesia, "week desc")
    suspend fun newIndonesia() = items(indonesia, "publicdate desc")
}

class Commons(private val http: Http) : MusicSource {
    override suspend fun search(query: String, page: Int) = Found(
        commonsTracks(
            http.json(
                "https://commons.wikimedia.org/w/api.php?action=query&format=json&formatversion=2&generator=search" +
                    "&gsrsearch=${enc("filetype:audio $query")}&gsrnamespace=6&gsrlimit=$PAGE&gsroffset=${page * PAGE}" +
                    "&prop=videoinfo&viprop=url%7Csize%7Cmime%7Cextmetadata" +
                    "&viextmetadatafilter=Artist%7CLicenseShortName%7CObjectName",
            ),
        ).filter { it.durationMs >= 20_000 }, // shorter files are mostly pronunciations and sound effects
    )
}

class Openverse(private val http: Http) : MusicSource {
    override suspend fun search(query: String, page: Int) = try {
        Found(
            openverseTracks(
                http.json("https://api.openverse.org/v1/audio/?q=${enc(query)}&category=music&page_size=$PAGE&page=${page + 1}"),
            ).filter { isPlayableUrl(it.streamUrl) },
        )
    } catch (e: HttpError) {
        throw if (e.code == 429) IOException("Batas 10 pencarian Openverse hari ini sudah habis") else e
    }
}

class Jamendo(private val http: Http, private val clientId: suspend () -> String) : MusicSource {
    private suspend fun get(path: String, args: String): List<Track> {
        val id = clientId().ifEmpty { throw IOException("Isi Client ID Jamendo di Pengaturan") }
        val json = http.json("https://api.jamendo.com/v3.0/$path/?client_id=${enc(id)}&format=json&audioformat=mp32&$args")
        val headers = json.optJSONObject("headers")
        if (headers?.optString("status") != "success") throw IOException(headers?.optString("error_message") ?: "Jawaban tidak terbaca")
        return jamendoTracks(json).filter { isPlayableUrl(it.streamUrl) }
    }

    override suspend fun search(query: String, page: Int) =
        Found(get("tracks", "search=${enc(query)}&include=licenses+musicinfo&limit=$PAGE&offset=${page * PAGE}"))

    override suspend fun albumTracks(id: String) = get("tracks", "album_id=${enc(id)}&include=licenses+musicinfo&limit=50")

    override suspend fun artist(id: String, name: String) =
        Found(get("tracks", "artist_id=${enc(id)}&include=licenses+musicinfo&order=popularity_total&limit=50"))

    /** Jamendo publishes lyrics written by the artists themselves, so showing them is allowed. */
    suspend fun lyrics(trackId: String): String {
        val id = clientId().ifEmpty { return "" }
        val json = http.json("https://api.jamendo.com/v3.0/tracks/?client_id=${enc(id)}&format=json&id=${enc(trackId)}&include=lyrics")
        return json.optJSONArray("results").objects().firstOrNull()?.optString("lyrics").orEmpty().trim()
    }
}
