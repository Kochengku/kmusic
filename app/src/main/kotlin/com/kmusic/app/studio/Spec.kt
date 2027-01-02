package com.kmusic.app.studio

import android.graphics.Bitmap
import com.kmusic.app.data.LyricLine
import com.kmusic.app.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

const val FPS = 30

/** How long a clip may be. Everything moves in whole cycles of this length, so the video loops without a jump. */
val Lengths = listOf(5, 8, 15, 20, 30)

/** shortcut: the sound of a clip is held in memory, ten minutes are about 110 MB; write it piece by piece before allowing more. */
const val MAX_SECONDS = 600

enum class LyricStyle(val label: String) { LINE("Per baris"), KARAOKE("Karaoke"), STACK("Bertumpuk") }

/** A tone laid over the photo. */
enum class Look(val label: String) { NONE("Asli"), MONO("Hitam putih"), WARM("Hangat"), COOL("Dingin"), FADED("Pudar") }

enum class Effect(val label: String) {
    GLOW("Cahaya"), PULSE("Ikut irama"), PARTICLES("Partikel"), PARALLAX("Paralaks"), TILT("Rotasi 3D"),
    WAVEFORM("Gelombang"), EQUALIZER("Equalizer"), REFLECTION("Pantulan"), GRADIENT("Gradasi bergerak"),
}

enum class StudioFont(val label: String, val res: Int, val variable: Boolean = false) {
    JAKARTA("Jakarta", R.font.jakarta, true), RIGHTEOUS("Righteous", R.font.righteous), SERIF("Serif", R.font.dmserif),
    PIXEL("Pixel", R.font.vt323), HAND("Tangan", R.font.caveat, true),
    ROUND("Nunito", R.font.nunito, true),
}

/**
 * How the lyric video is dressed. [panel] is the card (0 takes the colour of the cover), [ink] its text, [shade] lies over the blurred cover
 * behind it, [warm] and [cool] are the lights that wander through the picture (0 for none).
 */
enum class Theme(val label: String, val panel: Long, val ink: Long, val shade: Long, val warm: Long, val cool: Long, val font: StudioFont, val accent: Long = ink, val glow: Boolean = false) {
    DUSK("Senja", 0xF21A2438, 0xFFFFFFFF, 0x9E0C0A0C, 0xFFC2562A, 0xFF2F6390, StudioFont.ROUND),
    GLASS("Kaca Bening", 0x38FFFFFF, 0xFFFFFFFF, 0x52000000, 0xFFFFE2B8, 0xFF9CC7FF, StudioFont.JAKARTA),
    ALBUM("Warna Album", 0, 0xFFFFFFFF, 0x70000000, 0xFFFFC98A, 0xFF8FB8D8, StudioFont.JAKARTA),
    BLACK("Hitam Pekat", 0xFF141415, 0xFFFFFFFF, 0xFF000000, 0, 0, StudioFont.JAKARTA),
    WHITE("Putih Bersih", 0xFAFFFFFF, 0xFF171717, 0x99EFEFEC, 0xFFFFFFFF, 0xFFD5E4F2, StudioFont.JAKARTA),
    NEON("Neon", 0xF50A0B12, 0xFFFFFFFF, 0xDB050509, 0xFFFF2E88, 0xFF25D9E8, StudioFont.RIGHTEOUS, 0xFF38E1D6, glow = true),
    TAPE("Kaset Retro", 0xFFF0E2C3, 0xFF3B1F1A, 0x99542B16, 0xFFE9A23C, 0xFFB5432A, StudioFont.PIXEL, 0xFFB5432A),
    CANDY("Merah Muda", 0xFAFFE3EC, 0xFF5A1F38, 0x80E58AA6, 0xFFFFB3C7, 0xFFFFD9A8, StudioFont.HAND, 0xFFD93A6B),
    FOREST("Hutan", 0xF2142A20, 0xFFEAF4E6, 0xA3081610, 0xFF8FB04E, 0xFF2F7D5B, StudioFont.ROUND, 0xFF8FDD9F),
    SEA("Laut", 0xF20D2C3A, 0xFFE6F6FA, 0xA3051A24, 0xFF38C6CF, 0xFF2F6FB0, StudioFont.ROUND, 0xFF6FE3DC),
    COFFEE("Kopi Pagi", 0xF23A281D, 0xFFF5E9D8, 0xA31C100A, 0xFFD39A58, 0xFF8A5A34, StudioFont.SERIF),
    STAGE("Panggung Merah", 0xF22A0E12, 0xFFFFF1EE, 0xB3120305, 0xFFFF4A3A, 0xFF8A1226, StudioFont.RIGHTEOUS, 0xFFFF7A66),
}

/** What the user wants to make; each kind has its own frames, so they never mix. */
enum class Kind(val label: String) { LYRIC("Video lirik"), ALBUMS("Album melayang"), PHOTO("Foto dan lagu") }

enum class Template(val label: String, val kind: Kind, val font: StudioFont, val accent: Int, val effects: Set<Effect>) {
    LYRIC_VIDEO("Video Lirik", Kind.LYRIC, StudioFont.ROUND, 0xFFFFFFFF.toInt(), setOf(Effect.TILT, Effect.GRADIENT, Effect.PULSE)),
    FLOATING("Kartu Melayang", Kind.ALBUMS, StudioFont.JAKARTA, 0xFFFFFFFF.toInt(), setOf(Effect.PULSE)),
    AROUND("3D Dikelilingi Album", Kind.ALBUMS, StudioFont.JAKARTA, 0xFFF2B84B.toInt(), setOf(Effect.TILT, Effect.PARALLAX, Effect.PULSE)),
    PLAYER("Spotify Inspired", Kind.PHOTO, StudioFont.JAKARTA, 0xFF5BD68A.toInt(), setOf(Effect.GRADIENT, Effect.PULSE)),
    DARK_GLASS("Dark Glass", Kind.PHOTO, StudioFont.JAKARTA, 0xFFF2B84B.toInt(), setOf(Effect.WAVEFORM, Effect.PARALLAX, Effect.PULSE)),
    NEON("Neon Music", Kind.PHOTO, StudioFont.RIGHTEOUS, 0xFF38E1D6.toInt(), setOf(Effect.GLOW, Effect.PULSE, Effect.EQUALIZER, Effect.PARTICLES)),
    LIQUID("Liquid Glass", Kind.PHOTO, StudioFont.JAKARTA, 0xFFFFFFFF.toInt(), setOf(Effect.PARALLAX, Effect.EQUALIZER, Effect.PULSE)),
    RETRO("Retro Music", Kind.PHOTO, StudioFont.PIXEL, 0xFFD9542B.toInt(), setOf(Effect.TILT, Effect.EQUALIZER)),
    MINIMAL("Minimalist", Kind.PHOTO, StudioFont.JAKARTA, 0xFF171717.toInt(), setOf(Effect.WAVEFORM)),
    ALBUM_3D("3D Album Frame", Kind.PHOTO, StudioFont.JAKARTA, 0xFFF2B84B.toInt(), setOf(Effect.TILT, Effect.REFLECTION, Effect.PARALLAX, Effect.PULSE)),
    CINEMATIC("Cinematic Music", Kind.PHOTO, StudioFont.SERIF, 0xFFE8D9B5.toInt(), setOf(Effect.PARALLAX, Effect.PARTICLES)),
    VINYL("Piringan Hitam", Kind.PHOTO, StudioFont.RIGHTEOUS, 0xFFF2B84B.toInt(), setOf(Effect.GRADIENT, Effect.PULSE, Effect.EQUALIZER)),
    LYRICS("Kartu Lirik", Kind.LYRIC, StudioFont.JAKARTA, 0xFFFF5C8A.toInt(), setOf(Effect.GRADIENT, Effect.PARALLAX, Effect.WAVEFORM)),
}

enum class Shape(val label: String, val width: Int, val height: Int) {
    STORY("9:16", 1080, 1920), SQUARE("1:1", 1080, 1080),
}

/** How the boxes of an album design are dressed; each is 520 wide and [height] high before its own size counts. */
enum class CardStyle(val label: String, val height: Float) {
    PLAYER("Pemutar", 780f), COVER("Sampul tebal", 520f), POLAROID("Polaroid", 640f), GLASS("Kaca", 650f), VINYL("Piringan hitam", 400f), CD("CD", 520f), NEON("Neon", 520f),
}

enum class Motion(val label: String) { BOB("Naik turun"), SWAY("Berayun"), TURN("Menoleh 3D"), BREATHE("Membesar mengecil"), DRIFT("Melayang bebas"), STILL("Diam") }

/**
 * One box for an album: its middle on a 1080 x 1920 page, its size, how far it turns sideways and how it leans.
 * Without a [card] it is not drawn, unless it stands for the [song] of the design.
 */
data class Seat(val x: Float, val y: Float, val size: Float, val turn: Float = 0f, val lean: Float = 0f, val card: AlbumCard? = null, val song: Boolean = false)

const val MAX_SEATS = 8

/** Ready places for any number of boxes. */
enum class Layout(val label: String) {
    SIDES("Kanan kiri"), CLOSE("Rapat ke tengah"), RING("Melingkar"), FAN("Kipas"), ROWS("Berbaris");

    fun seats(n: Int): List<Seat> = when (this) {
        SIDES -> listOf(
            Seat(250f, 706f, 0.86f, 34f, 5f), Seat(856f, 772f, 0.8f, -34f, 4.5f), Seat(226f, 1388f, 0.82f, 34f, -4.5f), Seat(862f, 1453f, 0.74f, -34f, -3f),
            Seat(540f, 300f, 0.56f, 0f, 2f), Seat(170f, 210f, 0.46f, 30f, -4f), Seat(910f, 240f, 0.46f, -30f, 4f), Seat(540f, 1680f, 0.5f, 0f, -2f),
        ).take(n)
        CLOSE -> listOf(
            Seat(214f, 564f, 0.74f, 30f, 4f), Seat(866f, 564f, 0.74f, -30f, -4f), Seat(214f, 1016f, 0.74f, 30f, -4f), Seat(866f, 1016f, 0.74f, -30f, 4f),
            Seat(540f, 250f, 0.56f), Seat(190f, 200f, 0.46f, 26f, -5f), Seat(890f, 200f, 0.46f, -26f, 5f), Seat(540f, 1290f, 0.5f),
        ).take(n)
        RING -> List(n) { i ->
            val a = 2 * PI.toFloat() * i / n - PI.toFloat() / 4
            Seat(540f + 340f * cos(a), 900f + 560f * sin(a), if (n > 5) 0.5f else 0.62f, -30f * cos(a))
        }
        FAN -> List(n) { i ->
            val k = i - (n - 1) / 2f
            Seat(540f + k * min(210f, 760f / n), 560f + 16f * k * k, 0.72f, 0f, k * 8f)
        }
        ROWS -> List(n) { i ->
            val step = min(780f, 1_760f / ((n + 1) / 2))
            // The last one of an odd number stands alone in the middle.
            Seat(if (i == n - 1 && i % 2 == 0) 540f else if (i % 2 == 0) 290f else 790f, 960f + (i / 2 - ((n + 1) / 2 - 1) / 2f) * step, min(0.86f, step / 860f))
        }
    }
}

data class StudioSpec(
    val template: Template = Template.LYRIC_VIDEO,
    val theme: Theme = Theme.DUSK,
    val shape: Shape = Shape.STORY,
    val title: String = "",
    val artist: String = "",
    /** The name of whoever made the lyric video; empty for none. */
    val maker: String = "",
    val font: StudioFont = template.font,
    val accent: Int = template.accent,
    val effects: Set<Effect> = template.effects,
    val zoom: Float = 1f,
    val photoX: Float = 0f, // -1..1, where the crop sits
    val photoY: Float = 0f,
    val textY: Float = 0f, // -1..1, moves the text block
    val durationMs: Long = 0,
    val bpm: Float = 0f,
    val seconds: Int = 15,
    /** Where in the song the clip starts. */
    val startMs: Long = 0,
    /** The clip lasts until the song is over, wherever it starts. */
    val toEnd: Boolean = false,
    /** Counted from the start of the clip. */
    val lyrics: List<LyricLine> = emptyList(),
    /** How long a live photo moves; never longer than the clip. */
    val liveSeconds: Int = 10,
    val showLyrics: Boolean = true,
    val lyricStyle: LyricStyle = LyricStyle.LINE,
    val lyricY: Float = 0.5f, // 0..1 of the page height
    /** Times the size the frame gives them. */
    val lyricSize: Float = 1f,
    /** White leaves the sung words of the karaoke style to the accent. */
    val lyricColor: Int = 0xFFFFFFFF.toInt(),
    val look: Look = Look.NONE,
    /** Whether the people of the photo stand in front of the albums. */
    val front: Boolean = true,
    /** -1..1, how close the cut-out follows the people, and 0..1, how soft its edge is. */
    val cutEdge: Float = 0f,
    val cutSoft: Float = 0.4f,
    val seats: List<Seat> = Layout.SIDES.seats(4).mapIndexed { i, seat -> seat.copy(song = i == 0) },
    val cardStyle: CardStyle = CardStyle.PLAYER,
    val motion: Motion = Motion.BOB,
) {
    fun clip(start: Long, length: Int, end: Boolean): StudioSpec {
        val from = start.coerceIn(0, (durationMs - if (end) 5_000L else length * 1000L).coerceAtLeast(0))
        return copy(startMs = from, seconds = if (end) ((durationMs - from) / 1000).toInt().coerceIn(5, MAX_SECONDS) else length, toEnd = end)
    }

    val liveLengths get() = listOf(3, 5, 10).filter { it < seconds } + minOf(seconds, 15)
    val liveLength get() = minOf(liveSeconds, seconds)

    /** Boxes are smaller on the square page, where there is less room. */
    val seatScale get() = if (shape == Shape.SQUARE) 0.62f else 1f

    fun withSeat(i: Int, change: (Seat) -> Seat) = copy(seats = seats.mapIndexed { k, seat -> if (k == i) change(seat) else seat })

    /** Albums keep their box; only the places change. */
    fun arranged(layout: Layout) = copy(seats = layout.seats(seats.size).zip(seats) { place, old -> place.copy(card = old.card, song = old.song) })

    fun withNewSeat(): StudioSpec {
        if (seats.size >= MAX_SEATS) return this
        val free = (if (template == Template.AROUND) Layout.CLOSE else Layout.SIDES).seats(MAX_SEATS).firstOrNull { p -> seats.none { hypot(it.x - p.x, it.y - p.y) < 150f } }
        return copy(seats = seats + (free ?: Seat(540f, 960f, 0.6f)).copy(song = template == Template.AROUND))
    }

    fun drawn(i: Int) = seats[i].let { it.card != null || it.song && (template == Template.AROUND || title.isNotEmpty()) }

    /** The topmost box at a spot of the page, both 0..1. */
    fun seatAt(x: Float, y: Float): Int? = seats.indices.lastOrNull { i ->
        val seat = seats[i]
        val half = seat.size * seatScale / 2
        drawn(i) && abs(x * 1080f - seat.x) < 520f * half && abs(y * 1920f - seat.y) < cardStyle.height * half * 1920f * shape.width / (1080f * shape.height)
    }

    /** A new template brings its own font, colour and effects; photo, text and positions stay. */
    /** Whoever switched the beat off keeps it off in the next frame. */
    fun with(t: Template) = copy(template = t, font = t.font, accent = t.accent, effects = if (Effect.PULSE in template.effects - effects) t.effects - Effect.PULSE else t.effects).let {
        when {
            t == Template.LYRIC_VIDEO -> it.with(theme)
            // The albums carry the colour, so the photo behind them gives its own away.
            t == Template.FLOATING && template != t -> it.copy(look = Look.MONO, showLyrics = false)
            t != Template.FLOATING && template == Template.FLOATING -> it.copy(look = Look.NONE, showLyrics = true)
            else -> it
        }
    }.let {
        // Each album frame has its own places and boxes; going to another kind and back changes nothing.
        if (t == template || t.kind != Kind.ALBUMS || template.kind != Kind.ALBUMS) it
        else if (t == Template.AROUND) it.arranged(Layout.CLOSE).let { s -> s.copy(cardStyle = CardStyle.COVER, seats = s.seats.map { seat -> seat.copy(song = true) }) }
        else it.arranged(Layout.SIDES).let { s -> s.copy(cardStyle = CardStyle.PLAYER, seats = s.seats.mapIndexed { i, seat -> seat.copy(song = i == 0) }) }
    }

    fun with(t: Theme) = copy(theme = t, font = t.font, accent = t.accent.toInt(), effects = if (t.glow) effects + Effect.GLOW else effects - Effect.GLOW)
}

/** One album in a design with several. */
data class AlbumCard(val title: String, val artist: String, val picture: Bitmap, val durationMs: Long = 0)
