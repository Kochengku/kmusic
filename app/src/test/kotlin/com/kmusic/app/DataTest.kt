package com.kmusic.app

import com.kmusic.app.data.*
import com.kmusic.app.studio.normalise
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** The JSON files are real answers from the sources, shortened. */
class DataTest {
    private fun json(name: String) = JSONObject(javaClass.getResource("/$name.json")!!.readText())
    private fun track(key: String, title: String, artist: String) = Track(key, Source.AUDIUS, title, artist, "https://a.example/$key")

    private fun check(tracks: List<Track>) {
        assertTrue(tracks.isNotEmpty())
        tracks.forEach {
            assertTrue(it.title, it.title.isNotBlank() && it.artist.isNotBlank() && it.license.isNotBlank())
            assertTrue(it.streamUrl, isPlayableUrl(it.streamUrl))
            assertTrue("${it.title} ${it.durationMs}", it.durationMs in 1_000..36_000_000)
            assertEquals(it, Track.fromJson(it.toJson()))
        }
    }

    @Test fun audius() = check(audiusTracks(json("audius").getJSONArray("data")))
    @Test fun commons() = check(commonsTracks(json("commons")))

    @Test fun gatedAudiusTracksAreSkipped() {
        val data = json("audius").getJSONArray("data")
        val before = audiusTracks(data).size
        data.getJSONObject(0).put("is_stream_gated", true)
        assertEquals(before - 1, audiusTracks(data).size)
    }

    @Test fun archiveItem() {
        val tracks = archiveTracks(json("archive_item"))
        check(tracks)
        assertEquals("I'm a Sir", tracks[0].title)
        assertEquals("Frau", tracks[0].artist)
        assertEquals("CC BY-NC-SA 3.0", tracks[0].license)
        assertEquals(205_320, tracks[0].durationMs)
    }

    @Test fun archiveItemWithoutLicenceIsRefused() {
        val item = json("archive_item")
        item.getJSONObject("metadata").remove("licenseurl")
        assertTrue(archiveTracks(item).isEmpty())
    }

    @Test fun openverse() {
        val tracks = openverseTracks(json("openverse"))
        check(tracks)
        assertTrue(tracks[0].lowUrl.endsWith("mp31"))
    }

    @Test fun lengths() {
        assertEquals(205_320, archiveLengthMs("205.32"))
        assertEquals(760_000, archiveLengthMs("12:40"))
        assertEquals(3_723_000, archiveLengthMs("1:02:03"))
        assertEquals(0, archiveLengthMs(""))
        assertEquals("1:02:03", formatDuration(3_723_000))
        assertEquals("3:05", formatDuration(185_000))
    }

    @Test fun mergeTakesTurnsAndDropsRepeats() {
        val a = listOf(track("a1", "Satu", "X"), track("a2", "Dua", "X"))
        val b = listOf(track("b1", "SATU!", "x"), track("b2", "Satu (Remix)", "X"))
        assertEquals(listOf("a1", "a2", "b2"), mergeResults(listOf(a, b)).map { it.key })
    }

    @Test fun onlySafeAddressesPlay() {
        assertTrue(isPlayableUrl("https://archive.org/a.mp3"))
        assertTrue(isPlayableUrl("content://media/1"))
        listOf("http://a.example/a.mp3", "file:///data/data/x", "", "https://", "javascript:alert(1)").forEach { assertFalse(it, isPlayableUrl(it)) }
    }

    @Test fun youtubeLinks() {
        listOf(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ", "https://youtu.be/dQw4w9WgXcQ?t=3", "https://m.youtube.com/watch?app=x&v=dQw4w9WgXcQ",
            "https://youtube.com/shorts/dQw4w9WgXcQ",
        ).forEach { assertEquals(it, "dQw4w9WgXcQ", youtubeLink(it)?.id) }
        val list = youtubeLink("https://www.youtube.com/playlist?list=PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI")!!
        assertTrue(list.playlist)
        assertEquals("PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI", list.id)
        listOf("lagu gamelan", "https://example.com/watch?v=dQw4w9WgXcQ", "https://youtu.be/pendek").forEach { assertNull(it, youtubeLink(it)) }
    }

    // Written after the reference of videos.list and search.list, not recorded.
    @Test fun youtubeAnswers() {
        val (song, live) = youtubeVideos(JSONObject("""{"items":[
            {"id":"aaaaaaaaaaa","snippet":{"title":"Lagu & Cinta","channelTitle":"Kanal","thumbnails":{"default":{"url":"https://i.ytimg.com/d.jpg"},"medium":{"url":"https://i.ytimg.com/m.jpg"}}},"contentDetails":{"duration":"PT1H2M3S"}},
            {"id":"bbbbbbbbbbb","snippet":{"title":"Radio","channelTitle":"Kanal"},"contentDetails":{"duration":"P0D"}}]}"""))
        assertEquals(Video("aaaaaaaaaaa", "Lagu & Cinta", "Kanal", "https://i.ytimg.com/m.jpg", 3_723_000), song)
        assertEquals(0L, live.durationMs)
        val lists = youtubePlaylists(JSONObject("""{"items":[{"id":{"kind":"youtube#playlist","playlistId":"PL123456789012"},
            "snippet":{"title":"Rock &amp; Roll &#39;90","channelTitle":"Kanal","thumbnails":{"high":{"url":"https://i.ytimg.com/h.jpg"}}}},
            {"id":{"kind":"youtube#video","videoId":"aaaaaaaaaaa"},"snippet":{}}]}"""))
        assertEquals(listOf(Video("PL123456789012", "Rock & Roll '90", "Kanal", "https://i.ytimg.com/h.jpg", playlist = true)), lists)
    }

    @Test fun youtubeErrors() {
        // Recorded from the API with a wrong key.
        val wrongKey = """{"error":{"code":400,"message":"API key not valid.","errors":[{"domain":"global","reason":"badRequest"}],"status":"INVALID_ARGUMENT","details":[{"reason":"API_KEY_INVALID","domain":"googleapis.com"},{"locale":"en-US"}]}}"""
        assertTrue(youtubeError(400, wrongKey).message!!.contains("tidak valid"))
        fun reason(r: String) = """{"error":{"code":403,"errors":[{"domain":"youtube.quota","reason":"$r"}]}}"""
        assertTrue(youtubeError(403, reason("quotaExceeded")).quota)
        assertTrue(youtubeError(429, "").quota)
        assertFalse(youtubeError(403, reason("accessNotConfigured")).quota)
        assertTrue(youtubeError(500, "<html>").message!!.contains("500"))
    }

    @Test fun envelopeIsScaled() {
        val e = normalise(List(60) { 0.1f + 0.01f * it })!!
        assertEquals(0f, e.first(), 0.001f)
        assertEquals(1f, e.last(), 0.001f)
        assertNull(normalise(List(60) { 0.2f })) // silence has no beat
        assertNull(normalise(listOf(1f)))
    }
}
