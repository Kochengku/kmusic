package com.kmusic.app.studio

import android.graphics.Bitmap
import com.kmusic.app.data.LyricLine
import com.kmusic.app.R

const val FPS = 30

/** How long a clip may be. Everything moves in whole cycles of this length, so the video loops without a jump. */
val Lengths = listOf(5, 8, 15, 20, 30)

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
    /** Counted from the start of the clip. */
    val lyrics: List<LyricLine> = emptyList(),
    val showLyrics: Boolean = true,
    val lyricStyle: LyricStyle = LyricStyle.LINE,
    val lyricY: Float = 0.5f, // 0..1 of the page height
    val look: Look = Look.NONE,
    /** Whether the people of the photo stand in front of the albums. */
    val front: Boolean = true,
) {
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
    }

    fun with(t: Theme) = copy(theme = t, font = t.font, accent = t.accent.toInt(), effects = if (t.glow) effects + Effect.GLOW else effects - Effect.GLOW)
}

/** One album in a design with several. */
data class AlbumCard(val title: String, val artist: String, val picture: Bitmap, val durationMs: Long = 0)
