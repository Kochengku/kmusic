package com.kmusic.app.studio

import com.kmusic.app.data.LyricLine
import com.kmusic.app.R

const val FPS = 30

/** How long a clip may be. Everything moves in whole cycles of this length, so the video loops without a jump. */
val Lengths = listOf(5, 8, 15)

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
}

enum class Template(val label: String, val font: StudioFont, val accent: Int, val effects: Set<Effect>) {
    AROUND("3D Dikelilingi Album", StudioFont.JAKARTA, 0xFFF2B84B.toInt(), setOf(Effect.TILT, Effect.PARALLAX, Effect.PULSE)),
    PLAYER("Spotify Inspired", StudioFont.JAKARTA, 0xFF5BD68A.toInt(), setOf(Effect.GRADIENT, Effect.PULSE)),
    DARK_GLASS("Dark Glass", StudioFont.JAKARTA, 0xFFF2B84B.toInt(), setOf(Effect.WAVEFORM, Effect.PARALLAX, Effect.PULSE)),
    NEON("Neon Music", StudioFont.RIGHTEOUS, 0xFF38E1D6.toInt(), setOf(Effect.GLOW, Effect.PULSE, Effect.EQUALIZER, Effect.PARTICLES)),
    LIQUID("Liquid Glass", StudioFont.JAKARTA, 0xFFFFFFFF.toInt(), setOf(Effect.PARALLAX, Effect.EQUALIZER, Effect.PULSE)),
    RETRO("Retro Music", StudioFont.PIXEL, 0xFFD9542B.toInt(), setOf(Effect.TILT, Effect.EQUALIZER)),
    MINIMAL("Minimalist", StudioFont.JAKARTA, 0xFF171717.toInt(), setOf(Effect.WAVEFORM)),
    ALBUM_3D("3D Album Frame", StudioFont.JAKARTA, 0xFFF2B84B.toInt(), setOf(Effect.TILT, Effect.REFLECTION, Effect.PARALLAX, Effect.PULSE)),
    CINEMATIC("Cinematic Music", StudioFont.SERIF, 0xFFE8D9B5.toInt(), setOf(Effect.PARALLAX, Effect.PARTICLES)),
    VINYL("Piringan Hitam", StudioFont.RIGHTEOUS, 0xFFF2B84B.toInt(), setOf(Effect.GRADIENT, Effect.PULSE, Effect.EQUALIZER)),
    LYRICS("Kartu Lirik", StudioFont.JAKARTA, 0xFFFF5C8A.toInt(), setOf(Effect.GRADIENT, Effect.PARALLAX, Effect.WAVEFORM)),
}

enum class Shape(val label: String, val width: Int, val height: Int) {
    STORY("9:16", 1080, 1920), SQUARE("1:1", 1080, 1080),
}

data class StudioSpec(
    val template: Template = Template.DARK_GLASS,
    val shape: Shape = Shape.STORY,
    val title: String = "",
    val artist: String = "",
    val font: StudioFont = template.font,
    val accent: Int = template.accent,
    val effects: Set<Effect> = template.effects,
    val zoom: Float = 1f,
    val photoX: Float = 0f, // -1..1, where the crop sits
    val photoY: Float = 0f,
    val textY: Float = 0f, // -1..1, moves the text block
    val durationMs: Long = 0,
    val bpm: Float = 0f,
    val seconds: Int = 8,
    /** Where in the song the clip starts. */
    val startMs: Long = 0,
    /** Counted from the start of the clip. */
    val lyrics: List<LyricLine> = emptyList(),
    val lyricStyle: LyricStyle = LyricStyle.LINE,
    val lyricY: Float = 0.5f, // 0..1 of the page height
    val look: Look = Look.NONE,
) {
    /** A new template brings its own font, colour and effects; photo, text and positions stay. */
    fun with(t: Template) = copy(template = t, font = t.font, accent = t.accent, effects = t.effects)
}
