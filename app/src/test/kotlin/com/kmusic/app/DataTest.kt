package com.kmusic.app

import com.kmusic.app.studio.stillAt
import com.kmusic.app.studio.Effect
import com.kmusic.app.studio.StudioSpec
import com.kmusic.app.studio.Template
import com.kmusic.app.studio.CardStyle
import com.kmusic.app.studio.Layout
import com.kmusic.app.studio.MAX_SEATS
import com.kmusic.app.studio.MAX_SECONDS
import com.kmusic.app.studio.Shape
import com.kmusic.app.studio.cut
import com.kmusic.app.studio.livePhoto
import com.kmusic.app.studio.withoutCrumbs
import com.kmusic.app.player.Videos
import com.kmusic.app.data.*
import com.kmusic.app.studio.Pcm
import com.kmusic.app.studio.envelope
import com.kmusic.app.studio.fadedAt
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

    @Test fun videosBecomeSongsAndBack() {
        val song = Video("aaaaaaaaaaa", "Kangen", "Dewa 19 - Topic", "https://i.ytimg.com/m.jpg", 300_000)
        val clip = Video("bbbbbbbbbbb", "Dewa 19 - Kangen (Official Video) | Aquarius", "Aquarius", "https://i.ytimg.com/n.jpg", 310_000)
        assertTrue(song.coverOnly && !clip.coverOnly)
        assertEquals("Dewa 19", song.toTrack().artist)
        listOf(song, clip).forEach { assertEquals(it, it.toTrack().toVideo()) }
        assertFalse("our own player must never take it", isPlayableUrl(song.toTrack().streamUrl))
        assertEquals("Dewa 19 - Kangen", songName(clip.title))
        assertEquals("Intro (Live)".substringBefore(" ("), songName("Intro (Live)"))
        assertEquals("(Official Video)", songName("(Official Video)"))
    }

    @Test fun videoQueue() {
        val list = listOf("a", "b", "c").map { Video(it, it, "Kanal", "", 1000) }
        val said = mutableListOf<String>()
        val noted = mutableListOf<String>()
        val v = Videos({ said += it }) { noted += it.title }
        v.play(list, list[1])
        assertTrue(v.open && v.now == list[1])
        v.onState(3); v.onState(1); v.onState(2); v.onState(1)
        assertEquals(listOf("b"), noted) // a pause does not count as a second play
        v.onState(0)
        assertEquals(list[2], v.now)
        val turn = v.turn
        v.onState(0) // the end of the list
        assertEquals(turn, v.turn)
        v.cycleRepeat(); v.next()
        assertEquals(list[0], v.now)
        v.onError(150)
        assertEquals(list[1], v.now)
        assertEquals(1, said.size)
        v.add(Video("d", "d", "Kanal", ""), next = true)
        assertEquals("d", v.queue[2].id)
        v.close()
        assertNull(v.now)
        v.onState(1) // a late report of the player that is gone
        assertEquals(1, noted.size)
    }

    @Test fun lyrics() {
        val song = parseLyrics("[ar:Seseorang]\n[00:10.50]Satu\n[00:12]Dua\n[01:00.00][00:20.5]Ulang\n[00:15.00]\n[Chorus]")
        assertEquals(listOf(10_500L to "Satu", 12_000L to "Dua", 15_000L to "", 20_500L to "Ulang", 60_000L to "Ulang"), song.map { it.at to it.text })
        assertTrue(song.timed)
        assertEquals(song, parseLyrics(song.toLrc()))
        val plain = parseLyrics("[Verse 1]\nSatu\n\n Dua ")
        assertEquals(listOf("Satu", "Dua"), plain.map { it.text })
        assertFalse(plain.timed || emptyList<LyricLine>().timed)
        // Starts in the middle of "Dua" and ends before "Ulang".
        assertEquals(listOf(LyricLine(0, "Dua"), LyricLine(2_000, "")), clipLines(song, 13_000, 5_000))
        assertEquals(listOf(LyricLine(2_500, "Satu"), LyricLine(4_000, "Dua"), LyricLine(7_000, "")), clipLines(song, 8_000, 8_000))
        assertEquals(emptyList<LyricLine>(), clipLines(song, 0, 5_000))
        assertEquals(listOf(0L, 4_000L), spread(listOf("a", "b"), 8_000).map { it.at })
        assertEquals(emptyList<LyricLine>(), spread(emptyList(), 8_000))
        val still = StudioSpec(Template.DARK_GLASS, lyrics = listOf(LyricLine(0, ""), LyricLine(500, "a"), LyricLine(2_000, "b")))
        assertEquals(1.25f, still.stillAt(), 0.001f)
        // The lyric video is still dark then, so its picture shows the next line.
        assertEquals(8.5f, still.with(Template.LYRIC_VIDEO).stillAt(), 0.001f)
        val calm = StudioSpec(Template.FLOATING, effects = emptySet())
        assertFalse(Effect.PULSE in calm.with(Template.AROUND).effects)
        assertTrue(Effect.PULSE in StudioSpec(Template.FLOATING).with(Template.AROUND).effects)
    }

    @Test fun albumBoxesCanBeMovedAddedAndArranged() {
        var spec = StudioSpec(Template.FLOATING, title = "Lagu")
        // Only the first box shows something before albums are chosen, so only that one can be taken.
        assertEquals(0, spec.seatAt(250 / 1080f, 706 / 1920f))
        assertNull(spec.seatAt(856 / 1080f, 772 / 1920f))
        // Emptied or taken away, it does not come back through another box.
        assertFalse(spec.withSeat(0) { it.copy(song = false) }.arranged(Layout.RING).let { s -> s.seats.indices.any(s::drawn) })
        assertFalse(spec.copy(seats = spec.seats.drop(1)).drawn(0))
        spec = spec.withSeat(0) { it.copy(x = 540f, y = 1700f) }
        assertEquals(0, spec.seatAt(0.5f, 1700 / 1920f))
        assertNull(spec.seatAt(250 / 1080f, 706 / 1920f))
        // The square page is half as high, so the same box covers more of its height.
        assertEquals(0, spec.copy(shape = Shape.SQUARE).seatAt(0.5f, 1_420 / 1920f))
        repeat(10) { spec = spec.withNewSeat() }
        assertEquals(MAX_SEATS, spec.seats.size)
        assertEquals(MAX_SEATS, spec.seats.map { it.x to it.y }.distinct().size)
        for (l in Layout.entries) for (n in 1..MAX_SEATS) assertTrue("$l $n", l.seats(n).let { all -> all.size == n && all.all { it.x in 0f..1080f && it.y in 0f..1920f && it.size > 0.3f } })
        assertEquals(CardStyle.COVER, spec.with(Template.AROUND).cardStyle)
        assertEquals(spec.seats, spec.with(Template.LYRIC_VIDEO).with(Template.FLOATING).seats)
    }

    @Test fun theLookOfTheWordsStaysWithAnotherFrame() {
        val spec = StudioSpec(Template.DARK_GLASS, lyricSize = 1.4f, lyricColor = 0xFFFF5C8A.toInt())
        for (t in Template.entries) assertEquals("$t", 1.4f to 0xFFFF5C8A.toInt(), spec.with(t).let { it.lyricSize to it.lyricColor })
    }

    @Test fun aClipCanLastUntilTheSongIsOver() {
        val song = StudioSpec(durationMs = 200_500)
        assertEquals(170_500L to 30, song.clip(190_000, 30, false).let { it.startMs to it.seconds })
        assertEquals(40_000L to 160, song.clip(40_000, 30, true).let { it.startMs to it.seconds })
        assertEquals(195_500L to 5, song.clip(900_000, 30, true).let { it.startMs to it.seconds })
        assertEquals(MAX_SECONDS, StudioSpec(durationMs = 5_000_000).clip(0, 15, true).seconds)
    }

    @Test fun onlyTheLargestPartsOfACutOutStay() {
        val side = 40
        val sure = FloatArray(side * side)
        for (y in 5 until 35) for (x in 5 until 25) sure[y * side + x] = 1f
        sure[10 * side + 26] = 0.4f // the soft edge of the person
        sure[3 * side + 36] = 0.9f // a crumb
        val clean = withoutCrumbs(sure, side)
        assertEquals(1f, clean[20 * side + 10], 0f)
        assertEquals(0.4f, clean[10 * side + 26], 0f)
        assertEquals(0f, clean[3 * side + 36], 0f)
    }

    @Test fun livePhotoHoldsPictureAndVideo() {
        val still = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3)
        val video = ByteArray(5_000) { (it % 100).toByte() }
        val all = livePhoto(still, video, 1_500_000)
        val text = String(all, Charsets.ISO_8859_1)
        val length = Regex("""MotionPhoto" Item:Length="(\d+)"""").find(text)!!.groupValues[1].toInt()
        // Readers count from the end of the file.
        assertArrayEquals(video, all.copyOfRange(all.size - length, all.size - length + video.size))
        assertTrue("""MicroVideoOffset="$length"""" in text && text.endsWith("SEFT"))
        assertEquals((all[4].toInt() and 255) * 256 + (all[5].toInt() and 255), text.indexOf("</x:xmpmeta>") + 12 - 4)
        assertEquals(listOf<Byte>(1, 2, 3), all.copyOfRange(text.indexOf("</x:xmpmeta>") + 12, text.indexOf("</x:xmpmeta>") + 15).toList())
        val pcm = Pcm(100, 2, ShortArray(1_000) { it.toShort() })
        assertEquals(200.toShort(), pcm.cut(1f, 3)!!.data.first())
        assertEquals(600, pcm.cut(1f, 3)!!.data.size)
        assertNull(pcm.cut(9f, 3))
    }

    @Test fun songsAreRecognised() {
        fun song(title: String, artist: String, seconds: Long) = Track("YOUTUBE:x", Source.YOUTUBE, title, artist, "", durationMs = seconds * 1000)
        val clip = song("Dewa 19 feat. Ari Lasso - Kangen (Official Music Video) | Aquarius", "Aquarius Musikindo", 300)
        assertEquals(listOf("dewa 19 kangen"), songAsks(clip))
        assertEquals(listOf("kangen dewa 19", "kangen"), songAsks(song("Kangen", "Dewa 19", 300)))
        assertEquals("aespa whiplash", songAsks(song("aespa 에스파 'Whiplash' MV", "SMTOWN", 183)).last())
        assertTrue(clip.isSong("Kangen", "Dewa 19") && clip.isSong("Dewa 19 - Kangen (Lyrics)", "Dewa 19"))
        val file = Track("LOCAL:x", Source.LOCAL, "Kangen", "Dewa 19", "", durationMs = clip.durationMs + 1_000)
        assertEquals(1_000L, file.soundOff(clip))
        // The record is often shorter than its video; a concert or another song is something else.
        assertEquals(20_000L, file.copy(durationMs = clip.durationMs - 20_000).soundOff(clip))
        val untagged = file.copy(title = "Dewa_19_-_Kangen", artist = "Artis tidak diketahui")
        assertEquals(1_000L, untagged.soundOff(clip))
        for (other in listOf(
            file.copy(durationMs = clip.durationMs + 60_000), file.copy(title = "Kangen (Live)", durationMs = clip.durationMs + 20_000), file.copy(durationMs = 0),
            file.copy(artist = "Tiara"), untagged.copy(title = "Tiara - Kangen"), untagged.copy(title = "Dewa 19 - Dewi"), file.copy(source = Source.AUDIUS, license = "All rights reserved"),
        )) assertNull("$other", other.soundOff(clip))
        assertEquals(1_000L, file.copy(source = Source.AUDIUS, license = "Attribution CC BY").soundOff(clip))
        assertEquals("dewa 19", plainQuery("  Dewa   19 "))
        assertFalse(clip.isSong("Kangen", "Tiara") || clip.isSong("Kangen Band", "Dewa 19") || clip.isSong("", "Dewa 19"))
        val found = JSONObject("""{"items":[
            {"trackName":"Kangen","artistName":"Orang Lain","duration":300,"syncedLyrics":"[00:01.00]salah","plainLyrics":"salah"},
            {"trackName":"Kangen","artistName":"Dewa 19","duration":334,"syncedLyrics":"[00:01.00]jauh","plainLyrics":"jauh"},
            {"trackName":"Kangen","artistName":"Dewa 19","duration":301,"syncedLyrics":"[00:02.00]tepat","plainLyrics":"tepat"}]}""").getJSONArray("items").objects()
        assertEquals("[00:02.00]tepat", pickLyrics(found, clip))
        assertEquals("jauh", pickLyrics(found, clip.copy(durationMs = 360_000))) // another length: words without times
        assertEquals("", pickLyrics(found, song("Lagu Lain", "Dewa 19", 300)))
        val record = JSONObject("""{"data":[{"title":"Kangen","duration":299,"artist":{"name":"Dewa 19"},"album":{"cover_xl":"c"},"preview":"p"}]}""").getJSONArray("data").objects()
        assertEquals(Release("c", "p", "Kangen", "Dewa 19", 299_000), pickRelease(record, clip))
        assertTrue(clip.copy(license = "CC BY-NC 4.0").soundAllowed && clip.copy(license = "CC0").soundAllowed)
        assertTrue(clip.copy(license = "Attribution-NonCommercial-ShareAlike CC BY-NC-SA").soundAllowed)
        for (no in listOf("", "CC BY-NC-ND 3.0", "Attribution-NoDerivs CC BY-ND", "All rights reserved", "Diunggah artis di Audius")) assertFalse(no, clip.copy(license = no).soundAllowed)
    }

    @Test fun coverStepsAsideWhenTheSongStands() {
        val v = Videos({}) {}
        v.play(listOf(Video("a", "a", "Kanal", "", 200_000)), Video("a", "a", "Kanal", "", 200_000))
        v.report(0, 0, clock = 10_000)
        assertTrue(v.covered)
        v.report(0, 0, clock = 15_500) // nothing heard for five seconds: an advertisement or a question
        assertFalse(v.covered)
        v.onState(1)
        v.report(500, 200_000, clock = 16_000)
        assertTrue(v.covered)
        v.report(900, 30_000, clock = 16_500) // the length of something else
        assertFalse(v.covered)
        v.report(1_000, 200_000, clock = 17_000)
        v.onState(2)
        v.report(1_000, 200_000, clock = 60_000) // a pause is no fault
        assertTrue(v.covered)
        v.onError(150)
        assertFalse(v.covered)
    }

    @Test fun soundHasSoftEdges() {
        val pcm = Pcm(8_000, 1, ShortArray(16_000) { if (it / 800 % 2 == 0) 10_000 else 1_000 })
        assertEquals(listOf(0, 5_000, 10_000), listOf(0, 500, 1_600).map { pcm.fadedAt(it).toInt() })
        assertEquals(0, pcm.fadedAt(15_999).toInt())
        assertEquals(60, pcm.envelope()!!.size)
    }

    @Test fun envelopeIsScaled() {
        val e = normalise(List(60) { 0.1f + 0.01f * it })!!
        assertEquals(0f, e.first(), 0.001f)
        assertEquals(1f, e.last(), 0.001f)
        assertNull(normalise(List(60) { 0.2f })) // silence has no beat
        assertNull(normalise(listOf(1f)))
    }
}
