package com.kmusic.app.studio

import kotlin.math.min
import android.text.style.ForegroundColorSpan
import android.text.StaticLayout
import android.text.Spanned
import android.text.SpannableString
import android.text.Layout
import android.graphics.ColorMatrixColorFilter
import android.graphics.ColorMatrix
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.get
import androidx.core.graphics.scale
import androidx.core.graphics.withSave
import com.kmusic.app.data.formatDuration
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Draws one moment of a design. The preview, the PNG and every video frame use this same code.
 * All sizes are for a 1080 wide page; [draw] scales the canvas to fit. Not thread safe: use one per thread.
 */
class StudioRenderer(
    private val context: Context, private val photo: Bitmap, cover: Bitmap?, private val envelope: FloatArray?,
    /** The people of the photo without their background. */
    private val front: Bitmap?,
) {
    private val soft = blurred(photo)
    private val tint = dominantColor(photo)
    /** The place of an album never shows the user's photo. */
    private val cover = cover ?: blankCover(tint)
    private val coverSoft by lazy { if (this.cover === photo) soft else blurred(this.cover) }
    private val coverTint by lazy { dominantColor(this.cover) }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val camera = Camera()
    private val warp = Matrix()
    private val path = Path()
    private val dots = Random(7).let { r -> List(34) { floatArrayOf(r.nextFloat(), r.nextFloat(), 2f + r.nextFloat() * 5f, 1f + r.nextInt(2), r.nextFloat()) } }

    private var h = 1920f
    private var t = 0f
    private lateinit var s: StudioSpec
    private val loop get() = s.seconds.toFloat()
    /** How long a movement takes before it repeats. In a long clip it repeats several times instead of slowing down. */
    private val swing get() = loop / max(1, s.seconds / 30)

    private fun has(e: Effect) = e in s.effects

    /** -1..1, [cycles] whole turns per swing. */
    private fun wave(cycles: Int, phase: Float = 0f) = sin(2 * PI.toFloat() * (t / swing * cycles + phase))

    /** Loudness 0..1: measured from the song when available, else its tempo, else a slow breath. */
    private fun level(at: Float = t): Float {
        val time = ((at % loop) + loop) % loop
        if (envelope != null && envelope.isNotEmpty()) return envelope[(time * FPS).toInt() % envelope.size]
        if (s.bpm > 0) {
            val beats = max(1, (s.bpm * loop / 60).roundToInt())
            return exp(-3.5f * ((time / loop * beats) % 1f))
        }
        return 0.5f + 0.35f * sin(2 * PI.toFloat() * time / swing * 4)
    }

    private val pulse get() = if (has(Effect.PULSE)) level() else 0.4f

    fun draw(canvas: Canvas, width: Int, height: Int, seconds: Float, spec: StudioSpec) {
        s = spec
        t = seconds % loop
        h = 1080f * height / width
        canvas.withSave {
            scale(width / 1080f, width / 1080f)
            clipRect(0f, 0f, 1080f, h)
            when (spec.template) {
                Template.LYRIC_VIDEO -> lyricVideo()
                Template.FLOATING -> floating()
                Template.AROUND -> around()
                Template.PLAYER -> player()
                Template.DARK_GLASS -> darkGlass()
                Template.NEON -> neon()
                Template.LIQUID -> liquid()
                Template.RETRO -> retro()
                Template.MINIMAL -> minimal()
                Template.ALBUM_3D -> album3d()
                Template.CINEMATIC -> cinematic()
                Template.VINYL -> vinyl()
                Template.LYRICS -> lyricCard()
            }
            if (spec.template != Template.LYRIC_VIDEO) lyrics(540f, h * spec.lyricY, 920, if (tall) 74f else 56f)
        }
    }

    private val tall get() = h > 1400
    private val shift get() = s.textY * (if (tall) 260f else 110f)

    // Templates

    /** A player card standing in the blurred light of its own cover. It grows out of the dark and sinks back, so the loop has no seam. */
    private fun Canvas.lyricVideo() {
        full(coverSoft, 1.35f)
        drawColor(s.theme.shade.toInt())
        vertical(Color.TRANSPARENT, Color.argb(120, 0, 0, 0))
        lights(1f)
        particles()
        val open = 1f - (1f - (t / 1.5f).coerceAtMost(1f)).let { it * it * it }
        val size = (if (tall) 1f else 0.84f) * (0.5f + 0.5f * open) * (1f + 0.014f * pulse)
        withSave {
            translate(540f, h / 2)
            scale(size, size)
            translate(-540f, -956f)
            tilted(540f, 956f, 1.2f * wave(1, 0.25f), -2f + 3f * wave(1)) { playerCard() }
        }
        lights(0.3f) // a little of it falls on the card too
        extras(290f, h - 110f, 500f, if (tall) 90f else 0f)
        val dark = max(1f - t / 0.7f, 1f - (loop - t) / 0.7f).coerceIn(0f, 1f)
        drawColor(Color.argb((255 * dark).toInt(), 0, 0, 0))
    }

    private fun Canvas.playerCard() {
        val theme = s.theme
        val ink = theme.ink.toInt()
        val panel = if (theme.panel == 0L) ColorUtils.blendARGB(coverTint, Color.BLACK, 0.2f) else theme.panel.toInt()
        val card = RectF(190f, 401f, 890f, 1511f)
        glowFrame(card, 34f)
        shadow(card, 34f)
        fill.reset(Color.BLACK)
        fill.shader = LinearGradient(0f, card.top, 0f, card.bottom, panel, ColorUtils.setAlphaComponent(panel, Color.alpha(panel) * 4 / 5), Shader.TileMode.CLAMP)
        drawRoundRect(card, 34f, 34f, fill)
        if (theme.glow) tube(card, 34f, s.accent) else if (Color.alpha(panel) < 128) edge(card, 34f)
        val art = RectF(225f, 469f, 855f, 1099f)
        image(cover, art, 38f)
        lyrics(540f, art.top + art.height() * (0.5f + s.lyricY / 2), 570, 50f)
        label(s.title, 227f, 1158f, 540f, 44f, ink, bold = true)
        label(s.artist, 227f, 1210f, 540f, 35f, ColorUtils.setAlphaComponent(ink, 215))
        line.reset(ink, 4f)
        drawCircle(827f, 1163f, 23f, line)
        drawLine(817f, 1163f, 837f, 1163f, line)
        drawLine(827f, 1153f, 827f, 1173f, line)

        val now = t.toInt()
        label("%02d:%02d".format(Locale.ROOT, now / 60, now % 60), 213f, 1297f, 90f, 22f, ink)
        label("-%02d:%02d".format(Locale.ROOT, (s.seconds - now) / 60, (s.seconds - now) % 60), 874f, 1297f, 90f, 22f, ink, end = true)
        line.reset(ColorUtils.setAlphaComponent(ink, 60), 9f)
        drawLine(290f, 1289f, 776f, 1289f, line)
        line.reset(s.accent, 9f)
        drawLine(290f, 1289f, 290f + 486f * t / loop, 1289f, line)

        // Sound going out to a speaker.
        line.reset(ink, 5f)
        for (r in intArrayOf(12, 21, 30)) drawArc(272f - r, 1367f - r, 272f + r, 1367f + r, 130f, 280f, false, line)
        fill.reset(ink)
        path.rewind(); path.moveTo(272f, 1368f); path.lineTo(252f, 1397f); path.lineTo(292f, 1397f); path.close()
        drawPath(path, fill)
        for (side in intArrayOf(-1, 1)) {
            val x = 540f + side * 139f
            path.rewind(); path.moveTo(x - side * 15f, 1349f); path.lineTo(x + side * 11f, 1367f); path.lineTo(x - side * 15f, 1385f); path.close()
            drawPath(path, fill)
            drawRoundRect(x + side * 15f - 3f, 1349f, x + side * 15f + 3f, 1385f, 3f, 3f, fill)
            drawRoundRect(540f + side * 11f - 7f, 1339f, 540f + side * 11f + 7f, 1395f, 4f, 4f, fill)
            // One earbud of the pair.
            drawCircle(808f + side * 18f, 1352f, 14f, fill)
            drawRoundRect(808f + side * 11f - 4f, 1352f, 808f + side * 11f + 4f, 1397f, 4f, 4f, fill)
        }
        label(s.maker, 540f, 1452f, 500f, 27f, ink, bold = true, center = true)
    }

    /** Coloured light that swells and leaves from different sides, like a lamp passing behind the camera. */
    private fun Canvas.lights(strength: Float) {
        if (!has(Effect.GRADIENT) || s.theme.warm == 0L) return
        val turns = max(1, (swing / 5).toInt())
        fun lamp(x: Float, y: Float, color: Long, cycles: Int, phase: Float) {
            val power = wave(cycles, phase)
            if (power > 0) radial(x, y * h, 1000f, ColorUtils.setAlphaComponent(color.toInt(), (150 * power * strength).toInt()))
        }
        lamp(1000f, 0.05f, s.theme.warm, turns, 0f)
        lamp(40f, 0.6f, s.theme.cool, turns, 0.5f)
        lamp(0f, 0.95f, s.theme.warm, turns + 1, 0.7f)
    }

    private fun Canvas.player() {
        backdrop(ColorUtils.blendARGB(tint, Color.BLACK, 0.35f), 0xFF0E0E0F.toInt())
        particles()
        val side = if (tall) 920f else 600f
        val left = (1080 - side) / 2
        val top = if (tall) 260f else 70f
        tilted(540f, top + side / 2) {
            glowFrame(RectF(left, top, left + side, top + side), 28f)
            shadow(RectF(left, top, left + side, top + side), 28f)
            photo(RectF(left, top, left + side, top + side), 28f)
        }
        reflection(RectF(left, top, left + side, top + side), 28f)
        val y = top + side + (if (tall) 130f else 84f) + shift
        label(s.title, left, y, side, if (tall) 64f else 48f, Color.WHITE, bold = true)
        label(s.artist, left, y + if (tall) 62f else 46f, side, if (tall) 42f else 32f, 0xFFB3B3B3.toInt())
        val bar = y + if (tall) 140f else 90f
        extras(left, bar + if (tall) 330f else 0f, side, if (tall) 90f else 0f)
        progress(left, bar, side)
        controls(540f, bar + if (tall) 170f else 90f, if (tall) 1f else 0.62f)
    }

    private fun Canvas.darkGlass() {
        full(soft, 1.15f)
        drawColor(Color.argb(150, 10, 10, 12))
        drift()
        particles()
        val side = if (tall) 900f else 620f
        val left = (1080 - side) / 2
        val top = if (tall) 220f else 56f
        val tallness = if (tall) 1080f else 560f
        val card = RectF(left, top, left + side, top + tallness)
        tilted(card.centerX(), card.centerY()) {
            glowFrame(card, 56f)
            shadow(card, 56f)
            photo(card, 56f)
            edge(card, 56f)
        }
        reflection(card, 56f)
        val panel = if (tall) RectF(90f, 1390f + shift, 990f, 1690f + shift) else RectF(130f, 700f + shift, 950f, 980f + shift)
        glass(panel, 48f, Color.argb(90, 28, 28, 31))
        nowPlaying(panel)
    }

    private fun Canvas.neon() {
        drawColor(0xFF08080A.toInt())
        radial(540f, h * 0.42f, 900f, ColorUtils.setAlphaComponent(s.accent, (34 + 40 * pulse).toInt()))
        drift()
        particles()
        val side = if (tall) 800f else 560f
        val left = (1080 - side) / 2
        val top = if (tall) 330f else 90f
        val rect = RectF(left, top, left + side, top + side * if (tall) 1.12f else 1f)
        val second = shiftHue(s.accent, 150f)
        tilted(rect.centerX(), rect.centerY()) {
            photo(rect, 40f)
            tube(RectF(rect).apply { inset(-26f, -26f) }, 62f, s.accent)
            tube(RectF(rect).apply { inset(-52f, -52f) }, 84f, second)
        }
        reflection(rect, 40f)
        val y = rect.bottom + (if (tall) 200f else 130f) + shift
        if (has(Effect.GLOW)) glowText(s.title, y, if (tall) 86f else 60f, s.accent)
        label(s.title, 540f, y, 940f, if (tall) 86f else 60f, Color.WHITE, center = true)
        label(s.artist, 540f, y + if (tall) 70f else 48f, 900f, if (tall) 42f else 32f, ColorUtils.blendARGB(second, Color.WHITE, 0.4f), center = true)
        if (tall) extras(140f, y + 260f, 800f, 170f) else extras(240f, y + 145f, 600f, 70f)
    }

    private fun Canvas.liquid() {
        photo(RectF(0f, 0f, 1080f, h), 0f)
        vertical(Color.argb(30, 0, 0, 0), Color.argb(130, 0, 0, 0))
        drift()
        particles()
        val panel = if (tall) RectF(80f, 1400f + shift, 1000f, 1690f + shift) else RectF(80f, 730f + shift, 1000f, 1000f + shift)
        glowFrame(panel, 90f)
        shadow(panel, 90f)
        lens(panel, 90f)
        nowPlaying(panel, inset = 24f)
        // A drop that swells with the music.
        val r = 74f + 10f * pulse
        val cx = 1000f - 74f
        val cy = panel.top - 130f + 14f * wave(1)
        val drop = RectF(cx - r, cy - r, cx + r, cy + r)
        shadow(drop, r)
        lens(drop, r)
        bars(cx - 34f, cy + 26f, 68f, 52f, 4, Color.WHITE)
    }

    private fun Canvas.retro() {
        drawColor(0xFFF0E2C3.toInt())
        // A low sun of printed bands.
        val cx = 540f
        val cy = if (tall) 760f else 430f
        intArrayOf(0xFFE9B44C.toInt(), 0xFFE07A3F.toInt(), s.accent, 0xFF7A2E2E.toInt()).forEachIndexed { i, c ->
            fill.reset(c)
            drawCircle(cx, cy, (if (tall) 620f else 470f) - i * (if (tall) 62f else 48f) + 8f * pulse, fill)
        }
        particles(0xFF7A2E2E.toInt())
        val side = if (tall) 700f else 470f
        val frame = RectF(cx - side / 2 - 34f, cy - side / 2 - 34f, cx + side / 2 + 34f, cy + side / 2 + 130f)
        withSave {
            rotate(-3f, cx, cy)
            tilted(cx, cy) {
                shadow(frame, 6f)
                fill.reset(0xFFFBF7EC.toInt())
                drawRoundRect(frame, 6f, 6f, fill)
                photo(RectF(cx - side / 2, cy - side / 2, cx + side / 2, cy + side / 2), 2f)
                label(s.artist, cx, cy + side / 2 + 86f, side, 58f, 0xFF4A3A2A.toInt(), center = true)
            }
        }
        val y = (if (tall) 1400f else 880f) + shift
        label(s.title, 540f, y, 960f, if (tall) 120f else 88f, 0xFF3B1F1A.toInt(), center = true)
        if (tall) {
            reel(300f, y + 190f, 74f)
            reel(780f, y + 190f, 74f)
            line.reset(0xFF3B1F1A.toInt(), 6f)
            drawLine(300f, y + 264f, 780f, y + 264f, line)
            extras(410f, y + 235f, 260f, 90f)
        } else extras(390f, y + 120f, 300f, 60f)
    }

    private fun Canvas.minimal() {
        drawColor(0xFFF6F6F4.toInt())
        drift()
        particles(0xFF9A9A98.toInt())
        val m = 110f
        val rect = if (tall) RectF(m, 200f, 1080 - m, 1270f) else RectF(m, 80f, 1080 - m, 740f)
        tilted(rect.centerX(), rect.centerY()) { glowFrame(rect, 4f); photo(rect, 4f) }
        reflection(rect, 4f)
        val y = rect.bottom + (if (tall) 120f else 82f) + shift
        label(s.title, m, y, 860f, if (tall) 58f else 46f, 0xFF171717.toInt(), bold = true)
        label(s.artist, m, y + if (tall) 58f else 46f, 860f, if (tall) 36f else 30f, 0xFF6B6B6B.toInt())
        if (tall) extras(m, y + 220f, 860f, 90f) else extras(m, y + 130f, 860f, 50f)
    }

    private fun Canvas.album3d() {
        full(soft, 1.2f)
        drawColor(Color.argb(120, 12, 12, 14))
        drift()
        particles()
        val side = if (tall) 740f else 520f
        val cx = 540f
        val cy = if (tall) 760f else 390f
        val rect = RectF(cx - side / 2, cy - side / 2, cx + side / 2, cy + side / 2)
        val angle = if (has(Effect.TILT)) -22f + 16f * wave(1) else -18f
        tilted(cx, cy, 6f, angle) {
            glowFrame(rect, 10f)
            sleeve(rect, 10f, 14, 2.2f)
            photo(rect, 8f)
            sheen(rect, 8f)
            reflection(rect, 8f)
        }
        val y = (if (tall) 1440f else 860f) + shift
        label(s.title, 540f, y, 940f, if (tall) 76f else 56f, Color.WHITE, bold = true, center = true)
        label(s.artist, 540f, y + if (tall) 68f else 52f, 900f, if (tall) 42f else 32f, s.accent, center = true)
        extras(290f, y + (if (tall) 210f else 130f), 500f, if (tall) 90f else 50f)
    }

    private val softCovers = HashMap<Bitmap, Bitmap>()
    private val lamps = HashMap<Bitmap, Int>()

    /** Albums hang in the photo; whoever is in the photo stands before them. */
    private fun Canvas.floating() {
        val page = RectF(0f, 0f, 1080f, h)
        photo(page, 0f)
        vertical(Color.argb(20, 0, 0, 0), Color.argb(90, 0, 0, 0))
        drift()
        particles()
        boxes()
        extras(290f, h - 110f, 500f, if (tall) 90f else 50f)
        if (s.front && front != null) photo(page, 0f, layer = front)
    }

    /** The boxes at their places, each moving in its own time. */
    private fun Canvas.boxes() {
        val turns = max(1, (swing / 5).toInt())
        val chosen = s.seats.mapNotNull { it.card }
        s.seats.forEachIndexed { i, seat ->
            if (!s.drawn(i)) return@forEachIndexed
            val card = seat.card ?: if (s.template == Template.AROUND && chosen.isNotEmpty()) chosen[i % chosen.size] else AlbumCard(s.title, s.artist, cover, s.durationMs)
            val a = wave(turns, i * 0.27f)
            val b = wave(turns, i * 0.27f + 0.25f)
            var x = seat.x
            var y = seat.y * h / 1920f
            var size = seat.size * s.seatScale * (1f + 0.02f * pulse)
            var turn = seat.turn
            var lean = seat.lean
            when (s.motion) {
                Motion.BOB -> { y += 24f * s.seatScale * a; lean += 0.8f * b }
                Motion.SWAY -> { lean += 7f * a; y += 6f * b }
                Motion.TURN -> { turn += 36f * a; y += 8f * b }
                Motion.BREATHE -> size *= 1f + 0.07f * a
                Motion.DRIFT -> { x += 26f * a; y += 30f * s.seatScale * wave(2 * turns, i * 0.27f); lean += 2f * b }
                Motion.STILL -> {}
            }
            withSave {
                rotate(lean, x, y)
                tilted(x, y, 0f, turn, 14f) {
                    translate(x - 260f * size, y - s.cardStyle.height / 2 * size)
                    scale(size, size)
                    box(card, i, seat.turn)
                }
            }
        }
    }

    private fun Canvas.box(card: AlbumCard, i: Int, turn: Float) {
        val r = RectF(0f, 0f, 520f, s.cardStyle.height)
        when (s.cardStyle) {
            CardStyle.PLAYER -> albumCard(card, 0.12f + 0.17f * i)
            CardStyle.COVER -> {
                glowFrame(r, 24f)
                shadow(r, 24f)
                sleeve(r, 24f, 10, -turn * 0.1f)
                image(card.picture, r, 24f)
                edge(r, 24f)
            }
            CardStyle.POLAROID -> {
                glowFrame(r, 10f)
                shadow(r, 10f)
                fill.reset(0xFFF7F4ED.toInt())
                drawRoundRect(r, 10f, 10f, fill)
                image(card.picture, RectF(28f, 28f, 492f, 492f), 4f)
                label(card.title, 260f, 558f, 450f, 42f, 0xFF232323.toInt(), bold = true, center = true)
                label(card.artist, 260f, 604f, 450f, 30f, 0xFF66625A.toInt(), center = true)
            }
            CardStyle.GLASS -> {
                glowFrame(r, 46f)
                shadow(r, 46f)
                image(softCovers.getOrPut(card.picture) { blurred(card.picture) }, r, 46f)
                fill.reset(Color.argb(70, 0, 0, 0))
                drawRoundRect(r, 46f, 46f, fill)
                image(card.picture, RectF(28f, 28f, 492f, 492f), 30f)
                sheen(r, 46f)
                edge(r, 46f)
                label(card.title, 260f, 556f, 440f, 40f, Color.WHITE, bold = true, center = true)
                label(card.artist, 260f, 602f, 440f, 30f, Color.argb(210, 255, 255, 255), center = true)
            }
            CardStyle.VINYL -> {
                val sleeve = RectF(0f, 0f, 400f, 400f)
                record(330f, 200f, 186f) { image(card.picture, it, it.width() / 2) }
                glowFrame(sleeve, 14f)
                shadow(sleeve, 14f)
                image(card.picture, sleeve, 14f)
                edge(sleeve, 14f)
            }
            CardStyle.CD -> {
                glowFrame(r, 260f)
                shadow(r, 260f)
                withSave {
                    rotate(360f * max(1, (swing / 5).toInt()) * t / swing, 260f, 260f)
                    image(card.picture, r, 260f)
                }
                shine(260f, 260f, 260f)
                line.reset(Color.argb(150, 255, 255, 255), 5f)
                drawCircle(260f, 260f, 257f, line)
                fill.reset(Color.argb(190, 232, 234, 238))
                drawCircle(260f, 260f, 70f, fill)
                fill.reset(0xFF17171A.toInt())
                drawCircle(260f, 260f, 30f, fill)
            }
            CardStyle.NEON -> {
                shadow(r, 36f)
                image(card.picture, r, 36f)
                // White does not look lit, so each album then glows in its own colour.
                val own = lamps.getOrPut(card.picture) { ColorUtils.blendARGB(dominantColor(card.picture), Color.WHITE, 0.3f) }
                tube(r, 36f, if (s.accent == Color.WHITE) own else s.accent, glow = true)
            }
        }
    }

    /** A player of 520 x 780 dressed in the blurred colours of its cover; [played] is how much of the song has passed. */
    private fun Canvas.albumCard(card: AlbumCard, played: Float) {
        val r = RectF(0f, 0f, 520f, 780f)
        glowFrame(r, 40f)
        shadow(r, 40f)
        image(softCovers.getOrPut(card.picture) { blurred(card.picture) }, r, 40f)
        fill.reset(Color.argb(105, 0, 0, 0))
        drawRoundRect(r, 40f, 40f, fill)
        edge(r, 40f)
        image(card.picture, RectF(35f, 36f, 485f, 486f), 22f)
        val quiet = Color.argb(170, 255, 255, 255)
        label(card.title, 38f, 538f, 400f, 32f, Color.WHITE, bold = true)
        label(card.artist, 38f, 575f, 400f, 28f, quiet)
        bars(446f, 560f, 40f, 24f, 5, quiet, calm = !has(Effect.PULSE))
        fun rail(x: Float, y: Float, w: Float, part: Float, thick: Float) {
            line.reset(Color.argb(70, 255, 255, 255), thick)
            drawLine(x, y, x + w, y, line)
            line.reset(Color.argb(225, 255, 255, 255), thick)
            drawLine(x, y, x + w * part, y, line)
        }
        val part = (played + t * 1000f / max(60_000L, card.durationMs)).coerceAtMost(1f)
        rail(40f, 602f, 440f, part, 6f)
        if (card.durationMs > 0) {
            val at = (card.durationMs * part).toLong()
            label(formatDuration(at), 38f, 630f, 90f, 19f, quiet)
            label("-" + formatDuration(card.durationMs - at), 482f, 630f, 90f, 19f, quiet, end = true)
        }
        fill.reset(Color.WHITE)
        for (side in intArrayOf(-1, 1)) {
            drawRoundRect(260f + side * 11f - 6f, 642f, 260f + side * 11f + 6f, 686f, 4f, 4f, fill)
            path.rewind()
            for (x in floatArrayOf(112f, 138f)) { path.moveTo(260f + side * x, 647f); path.lineTo(260f + side * (x + 26f), 664f); path.lineTo(260f + side * x, 681f); path.close() }
            drawPath(path, fill)
        }
        rail(84f, 714f, 352f, 0.45f, 8f)
        fill.reset(quiet)
        for (x in floatArrayOf(44f, 458f)) { path.rewind(); path.moveTo(x, 710f); path.lineTo(x + 6f, 710f); path.lineTo(x + 14f, 703f); path.lineTo(x + 14f, 725f); path.lineTo(x + 6f, 718f); path.lineTo(x, 718f); path.close(); drawPath(path, fill) }
        line.reset(quiet, 2.5f)
        drawArc(470f, 706f, 482f, 722f, -60f, 120f, false, line)
        if (s.maker.isNotEmpty()) {
            fill.reset(Color.argb(50, 255, 255, 255))
            drawRoundRect(175f, 731f, 345f, 767f, 18f, 18f, fill)
            label(s.maker, 260f, 756f, 150f, 20f, Color.WHITE, center = true)
        }
    }

    /** The photo stands in front as a solid sleeve; the albums float around it. */
    private fun Canvas.around() {
        full(soft, 1.2f)
        drawColor(Color.argb(128, 12, 12, 14))
        drift()
        particles()
        boxes()
        val rect = if (tall) RectF(288f, 400f, 792f, 1180f) else RectF(340f, 110f, 740f, 710f)
        val angle = if (has(Effect.TILT)) 14f * wave(1) else -14f
        tilted(540f, rect.centerY(), 4f * wave(1, 0.25f), angle) {
            glowFrame(rect, 28f)
            shadow(rect, 28f)
            sleeve(rect, 28f, 16, -angle * 0.16f)
            photo(rect, 28f)
            sheen(rect, 28f)
            edge(rect, 28f)
            reflection(rect, 28f)
        }
        val y = (if (tall) 1440f else 860f) + shift
        label(s.title, 540f, y, 940f, if (tall) 76f else 56f, Color.WHITE, bold = true, center = true)
        label(s.artist, 540f, y + if (tall) 68f else 52f, 900f, if (tall) 42f else 32f, s.accent, center = true)
        extras(290f, y + (if (tall) 210f else 130f), 500f, if (tall) 90f else 50f)
    }

    private fun Canvas.cinematic() {
        photo(RectF(0f, 0f, 1080f, h), 0f, 1.06f + 0.03f * wave(1))
        vertical(Color.argb(70, 0, 0, 0), Color.argb(215, 0, 0, 0))
        drift()
        particles()
        val bar = if (tall) 170f else 90f
        fill.reset(Color.BLACK)
        drawRect(0f, 0f, 1080f, bar, fill)
        drawRect(0f, h - bar, 1080f, h, fill)
        val y = h - bar - (if (tall) 250f else 150f) + shift
        label(s.title, 540f, y, 960f, if (tall) 118f else 84f, Color.WHITE, center = true)
        line.reset(s.accent, 3f)
        val half = 60f + 60f * pulse
        drawLine(540f - half, y + 48f, 540f + half, y + 48f, line)
        label(s.artist, 540f, y + 120f, 900f, 40f, s.accent, center = true)
        extras(290f, y + 215f, 500f, 60f)
        glowFrame(RectF(0f, bar, 1080f, h - bar), 0f)
    }

    private fun Canvas.vinyl() {
        backdrop(ColorUtils.blendARGB(tint, Color.BLACK, 0.25f), 0xFF0B0B0D.toInt())
        drift()
        particles()
        val r = if (tall) 430f else 300f
        val cx = 540f
        val cy = if (tall) 760f else 390f
        val disc = RectF(cx - r, cy - r, cx + r, cy + r)
        glowFrame(disc, r)
        shadow(disc, r)
        record(cx, cy, r) { photo(it, it.width() / 2) }
        // The arm rests on the grooves and trembles a little with the music.
        val base = cx + r + 40f
        line.reset(0xFFD8D8DC.toInt(), 12f)
        path.rewind()
        path.moveTo(base, cy - r + 10f); path.lineTo(base, cy - r * 0.1f); path.lineTo(cx + r * 0.74f, cy + r * (0.36f + 0.01f * pulse))
        drawPath(path, line)
        fill.reset(0xFFD8D8DC.toInt())
        drawCircle(base, cy - r + 10f, 30f, fill)
        reflection(disc, r)
        val y = (if (tall) 1420f else 840f) + shift
        label(s.title, 540f, y, 940f, if (tall) 78f else 56f, Color.WHITE, bold = true, center = true)
        label(s.artist, 540f, y + if (tall) 66f else 50f, 900f, if (tall) 42f else 32f, s.accent, center = true)
        extras(290f, y + (if (tall) 210f else 130f), 500f, if (tall) 90f else 50f)
    }

    /** The words are the picture here; the song sits small above them. */
    private fun Canvas.lyricCard() {
        full(soft, 1.2f)
        drawColor(Color.argb(118, 10, 10, 14))
        drift()
        particles()
        val top = (if (tall) 210f else 70f) + shift
        val size = if (tall) 190f else 140f
        val art = RectF(90f, top, 90f + size, top + size)
        shadow(art, 28f)
        photo(art, 28f)
        val x = art.right + 36f
        label(s.title, x, top + size * 0.46f, 990f - x, if (tall) 54f else 42f, Color.WHITE, bold = true)
        label(s.artist, x, top + size * 0.78f, 990f - x, if (tall) 38f else 30f, 0xFFD0D0D4.toInt())
        if (s.lyrics.isEmpty()) label(s.title, 540f, h / 2, 940f, if (tall) 110f else 80f, Color.WHITE, bold = true, center = true)
        extras(90f, h - if (tall) 210f else 60f, 900f, if (tall) 110f else 70f)
    }

    private fun paragraph(value: CharSequence, size: Float, color: Int, width: Int): StaticLayout {
        typeface(true)
        text.color = color
        text.textSize = size
        text.textAlign = Paint.Align.LEFT
        return StaticLayout.Builder.obtain(value, 0, value.length, text, width).setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, 1.08f).setMaxLines(4).setEllipsize(TextUtils.TruncateAt.END).build()
    }

    /** The largest size up to [wanted] at which nothing is cut off, neither the last line nor a long word. */
    private fun fitting(value: CharSequence, wanted: Float, width: Int): Float {
        var size = wanted
        while (size > wanted * 0.3f) {
            val block = paragraph(value, size, Color.WHITE, width)
            if (block.getEllipsisCount(block.lineCount - 1) == 0 && value.split(' ').all { text.measureText(it) <= width }) break
            size *= 0.92f
        }
        return size
    }

    /** The line that is sung now, over the finished picture. */
    private fun Canvas.lyrics(x: Float, y: Float, width: Int, normal: Float) {
        if (!s.showLyrics) return
        val size = normal * s.lyricSize
        val now = t * 1000
        val i = s.lyrics.indexOfLast { it.at <= now }
        val current = s.lyrics.getOrNull(i) ?: return
        val end = s.lyrics.getOrNull(i + 1)?.at?.toFloat() ?: (loop * 1000)
        // Short lines fade faster, so every line is fully there for at least half of its time.
        val edge = min(220f, (end - current.at) / 4).coerceAtLeast(1f)
        val fade = min((now - current.at) / edge, (end - now) / edge).coerceIn(0f, 1f)
        val soft = (255 * fade).toInt()
        val own = s.lyricColor
        val karaoke = s.lyricStyle == LyricStyle.KARAOKE
        val dark = !karaoke && ColorUtils.calculateLuminance(own) < 0.1
        fun put(value: CharSequence, big: Float, color: Int, middle: Float, above: Boolean? = null) = withSave {
            if (value.isEmpty()) return@withSave
            // Around dark letters a dark shadow would hide them.
            val around = if (dark) Color.WHITE else Color.BLACK
            val fit = fitting(value, big, width)
            text.setShadowLayer(26f, 0f, if (dark) 0f else 3f, ColorUtils.setAlphaComponent(around, Color.alpha(color) * 9 / 10))
            val block = paragraph(value, fit, color, width)
            translate(x - width / 2f, if (above == null) middle - block.height / 2f else if (above) middle - block.height else middle)
            block.draw(this)
            text.clearShadowLayer()
        }
        when (s.lyricStyle) {
            LyricStyle.LINE -> put(current.text, size, ColorUtils.setAlphaComponent(own, soft), y + 22f * (1 - fade))
            LyricStyle.KARAOKE -> {
                val sung = (current.text.length * ((now - current.at) / (end - current.at) / 0.85f)).toInt().coerceIn(0, current.text.length)
                val words = SpannableString(current.text)
                // A dark accent would disappear on the photo.
                val sign = if (own == Color.WHITE) s.accent else own
                val bright = ColorUtils.blendARGB(sign, Color.WHITE, if (ColorUtils.calculateLuminance(sign) < 0.35) 0.6f else if (own == Color.WHITE) 0.1f else 0f)
                words.setSpan(ForegroundColorSpan(ColorUtils.setAlphaComponent(bright, soft)), 0, sung, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                put(words, size, Color.argb((soft * 0.78f).toInt(), 255, 255, 255), y)
            }
            LyricStyle.STACK -> {
                put(current.text, size, own, y)
                val half = paragraph(current.text, fitting(current.text, size, width), own, width).height / 2f + 26f
                val faint = ColorUtils.setAlphaComponent(own, 120)
                s.lyrics.getOrNull(i - 1)?.let { put(it.text, size * 0.66f, faint, y - half, above = true) }
                s.lyrics.getOrNull(i + 1)?.let { put(it.text, size * 0.66f, faint, y + half, above = false) }
            }
        }
    }

    // Building blocks

    private fun Paint.reset(c: Int, width: Float = 0f) {
        shader = null
        xfermode = null
        colorFilter = null
        color = c
        strokeWidth = width
    }

    private fun Canvas.nowPlaying(p: RectF, inset: Float = 0f) {
        val pad = 36f + inset
        val size = 128f
        val art = RectF(p.left + pad, p.top + 36f, p.left + pad + size, p.top + 36f + size)
        image(cover, art, 24f)
        val x = art.right + 28f
        val w = p.right - pad - x
        label(s.title, x, p.top + 92f, w, 46f, Color.WHITE, bold = true)
        label(s.artist, x, p.top + 144f, w, 34f, 0xFFD0D0D4.toInt())
        val y = p.bottom - 62f
        val extra = s.template == Template.DARK_GLASS && (has(Effect.WAVEFORM) || has(Effect.EQUALIZER))
        if (extra) extras(p.left + pad, y + 22f, p.width() - 2 * pad, 62f) else progress(p.left + pad, y - 6f, p.width() - 2 * pad)
    }

    /** Waveform and equaliser share one slot; with both on, the bars stand on the wave. */
    /** A turning record with a picture in its middle. */
    private fun Canvas.record(cx: Float, cy: Float, r: Float, middle: Canvas.(RectF) -> Unit) {
        withSave {
            rotate(360f * max(1, (swing / 4).toInt()) * t / swing, cx, cy)
            fill.reset(0xFF101012.toInt())
            drawCircle(cx, cy, r, fill)
            var groove = r * 0.62f
            while (groove < r - 8f) {
                line.reset(Color.argb(if (groove.toInt() % 3 == 0) 46 else 24, 255, 255, 255), 2f)
                drawCircle(cx, cy, groove, line)
                groove += 13f
            }
            val label = r * 0.56f
            middle(RectF(cx - label, cy - label, cx + label, cy + label))
        }
        shine(cx, cy, r)
        fill.reset(0xFF0B0B0D.toInt())
        drawCircle(cx, cy, 13f, fill)
    }

    /** The light stays where it is while the disc turns below it. */
    private fun Canvas.shine(cx: Float, cy: Float, r: Float) {
        fill.reset(Color.WHITE)
        fill.shader = LinearGradient(
            cx - r, cy - r, cx + r, cy + r,
            intArrayOf(Color.argb(54, 255, 255, 255), Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(34, 255, 255, 255)), floatArrayOf(0f, 0.38f, 0.62f, 1f), Shader.TileMode.CLAMP,
        )
        drawCircle(cx, cy, r, fill)
    }

    private fun Canvas.extras(x: Float, bottom: Float, w: Float, height: Float) {
        if (height <= 0) return
        if (has(Effect.EQUALIZER)) bars(x, bottom, w, height, (w / 24f).toInt().coerceAtLeast(4), s.accent)
        if (has(Effect.WAVEFORM)) {
            line.reset(s.accent, 5f)
            path.rewind()
            val mid = bottom - height / 2
            for (i in 0..96) {
                val u = i / 96f
                val a = level(t - (1 - u) * 2f) * sin(PI.toFloat() * u) // the last two seconds roll by
                val y = mid + a * height / 2 * sin(u * 60f + 2 * PI.toFloat() * t / swing * 8)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x + u * w, y)
            }
            drawPath(path, line)
        }
    }

    /** [calm] bars only sway and do not hear the song. */
    private fun Canvas.bars(x: Float, bottom: Float, w: Float, height: Float, count: Int, color: Int, calm: Boolean = false) {
        val gap = w / count
        fill.reset(color)
        for (i in 0 until count) {
            // Each bar hears the song a moment later than its neighbour nearer the middle.
            val far = abs(i - (count - 1) / 2f) / count
            val v = if (calm) 0.5f + 0.35f * wave(4, i * 0.37f) else (0.12f + 0.88f * level(t - far * 0.9f) * (1f - far * 0.7f) * (0.75f + 0.25f * wave(8 + i % 3, i * 0.37f))).coerceIn(0.08f, 1f)
            val bw = gap * 0.55f
            drawRoundRect(x + i * gap, bottom - v * height, x + i * gap + bw, bottom, bw / 2, bw / 2, fill)
        }
    }

    private fun Canvas.progress(x: Float, y: Float, w: Float) {
        val at = s.startMs + (t * 1000).toLong()
        val u = if (s.durationMs > 0) (at.toFloat() / s.durationMs).coerceIn(0f, 1f) else 0.15f + 0.7f * t / loop
        line.reset(Color.argb(80, 255, 255, 255), 8f)
        drawLine(x, y, x + w, y, line)
        line.reset(Color.WHITE, 8f)
        drawLine(x, y, x + w * u, y, line)
        fill.reset(Color.WHITE)
        drawCircle(x + w * u, y, 12f, fill)
        if (s.durationMs > 0) {
            label(formatDuration(at), x, y + 46f, 200f, 26f, 0xFFC4C4C8.toInt())
            label(formatDuration(s.durationMs), x + w, y + 46f, 200f, 26f, 0xFFC4C4C8.toInt(), end = true)
        }
    }

    private fun Canvas.controls(cx: Float, cy: Float, k: Float) = withSave {
        translate(cx, cy)
        scale(k, k)
        fill.reset(Color.WHITE)
        drawCircle(0f, 0f, 66f + 4f * pulse, fill)
        for (side in intArrayOf(-1, 1)) {
            path.rewind()
            path.moveTo(side * 170f, -30f); path.lineTo(side * 222f, 0f); path.lineTo(side * 170f, 30f); path.close()
            drawPath(path, fill)
            drawRoundRect(side * 228f - 4f, -30f, side * 228f + 4f, 30f, 4f, 4f, fill)
        }
        fill.reset(0xFF111111.toInt())
        drawRoundRect(-22f, -26f, -8f, 26f, 4f, 4f, fill)
        drawRoundRect(8f, -26f, 22f, 26f, 4f, 4f, fill)
    }

    private fun Canvas.reel(cx: Float, cy: Float, r: Float) = withSave {
        line.reset(0xFF3B1F1A.toInt(), 6f)
        drawCircle(cx, cy, r, line)
        rotate(360f * 2 * t / swing, cx, cy)
        fill.reset(0xFF3B1F1A.toInt())
        repeat(6) {
            rotate(60f, cx, cy)
            drawRoundRect(cx - 5f, cy - r + 16f, cx + 5f, cy - r + 40f, 4f, 4f, fill)
        }
        line.strokeWidth = 5f
        drawCircle(cx, cy, r * 0.32f, line)
    }

    private fun Canvas.tilted(cx: Float, cy: Float, rx: Float = 4f * wave(1, 0.25f), ry: Float = 9f * wave(1), away: Float = 26f, block: Canvas.() -> Unit) {
        // The album templates are always turned; the others only with the effect on.
        if (!has(Effect.TILT) && s.template != Template.ALBUM_3D && s.template != Template.AROUND && s.template != Template.FLOATING) return block()
        camera.save()
        camera.setLocation(0f, 0f, -away)
        camera.rotateX(rx)
        camera.rotateY(ry)
        camera.getMatrix(warp)
        camera.restore()
        warp.preTranslate(-cx, -cy)
        warp.postTranslate(cx, cy)
        val m = Matrix(warp)
        withSave { concat(m); block() }
    }

    /** The user's photo, cropped to fill [r]. With parallax it slides a little inside its frame. */
    private fun Canvas.photo(r: RectF, radius: Float, extraZoom: Float = 1f, layer: Bitmap = photo) {
        val move = has(Effect.PARALLAX)
        val zoom = s.zoom * extraZoom * if (move) 1.08f else 1f
        val k = max(r.width() / photo.width, r.height() / photo.height) * zoom
        val freeX = (photo.width * k - r.width()) / 2
        val freeY = (photo.height * k - r.height()) / 2
        val dx = (s.photoX + if (move) 0.35f * wave(1) else 0f).coerceIn(-1f, 1f) * freeX
        val dy = (s.photoY + if (move) 0.2f * wave(1, 0.25f) else 0f).coerceIn(-1f, 1f) * freeY
        textured(layer, k, r.centerX() - photo.width * k / 2 + dx, r.centerY() - photo.height * k / 2 + dy)
        drawRoundRect(r, radius, radius, fill)
    }

    private fun Canvas.image(b: Bitmap, r: RectF, radius: Float) {
        val k = max(r.width() / b.width, r.height() / b.height)
        textured(b, k, r.centerX() - b.width * k / 2, r.centerY() - b.height * k / 2)
        drawRoundRect(r, radius, radius, fill)
    }

    private val shaders = HashMap<Bitmap, BitmapShader>()

    private fun tone(red: Float, green: Float, blue: Float, saturation: Float, lift: Float = 0f) = ColorMatrixColorFilter(
        ColorMatrix().apply {
            setSaturation(saturation)
            postConcat(ColorMatrix(floatArrayOf(red, 0f, 0f, 0f, lift, 0f, green, 0f, 0f, lift, 0f, 0f, blue, 0f, lift, 0f, 0f, 0f, 1f, 0f)))
        },
    )
    private val filters = mapOf(
        Look.MONO to tone(1f, 1f, 1f, 0f), Look.WARM to tone(1.1f, 1.01f, 0.84f, 1.1f),
        Look.COOL to tone(0.88f, 1f, 1.14f, 0.95f), Look.FADED to tone(0.84f, 0.84f, 0.82f, 0.62f, 30f),
    )

    private fun textured(b: Bitmap, k: Float, x: Float, y: Float) {
        fill.reset(Color.BLACK)
        warp.setScale(k, k)
        warp.postTranslate(x, y)
        if (b === photo || b === soft || s.template == Template.LYRIC_VIDEO) fill.colorFilter = filters[s.look]
        fill.shader = shaders.getOrPut(b) { BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }.apply { setLocalMatrix(warp) }
    }

    /** The blurred photo as background; it moves against the photo, which gives the depth. */
    private fun Canvas.full(b: Bitmap, zoom: Float) {
        val k = max(1080f / b.width, h / b.height) * zoom
        val dx = if (has(Effect.PARALLAX)) -60f * wave(1) else 0f
        textured(b, k, 540f - b.width * k / 2 + dx, h / 2 - b.height * k / 2)
        drawRect(0f, 0f, 1080f, h, fill)
    }

    private fun Canvas.lens(r: RectF, radius: Float) {
        // The photo behind the glass, blurred, enlarged and brighter.
        val k = max(1080f / soft.width, h / soft.height) * 1.25f
        textured(soft, k, 540f - soft.width * k / 2, h / 2 - soft.height * k / 2)
        drawRoundRect(r, radius, radius, fill)
        fill.reset(Color.argb(70, 20, 20, 24))
        drawRoundRect(r, radius, radius, fill)
        edge(r, radius)
        line.reset(Color.WHITE, 5f)
        line.shader = LinearGradient(
            r.left, r.top, r.right, r.bottom,
            intArrayOf(Color.argb(220, 255, 255, 255), Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(150, 255, 255, 255)),
            floatArrayOf(0f, 0.3f, 0.7f, 1f), Shader.TileMode.CLAMP,
        )
        val i = RectF(r).apply { inset(4f, 4f) }
        drawRoundRect(i, radius - 4f, radius - 4f, line)
    }

    private fun Canvas.glass(r: RectF, radius: Float, color: Int) {
        shadow(r, radius)
        fill.reset(color)
        drawRoundRect(r, radius, radius, fill)
        edge(r, radius)
    }

    private fun Canvas.edge(r: RectF, radius: Float) {
        line.reset(Color.WHITE, 2f)
        line.shader = LinearGradient(0f, r.top, 0f, r.bottom, Color.argb(110, 255, 255, 255), Color.argb(24, 255, 255, 255), Shader.TileMode.CLAMP)
        drawRoundRect(r, radius, radius, line)
    }

    /** A stack of thin layers behind a cover; [step] is how far each one sticks out sideways. */
    private fun Canvas.sleeve(r: RectF, radius: Float, layers: Int, step: Float) {
        for (i in layers downTo 1) {
            fill.reset(ColorUtils.blendARGB(0xFF2C2C30.toInt(), 0xFF6A6A70.toInt(), i.toFloat() / layers))
            drawRoundRect(RectF(r).apply { offset(i * step, i * 0.5f) }, radius, radius, fill)
        }
    }

    /** Light crossing the sleeve as it turns. */
    private fun Canvas.sheen(r: RectF, radius: Float) {
        val x = r.centerX() + r.width() * wave(1)
        fill.reset(Color.WHITE)
        fill.shader = LinearGradient(
            x - 160f, r.top, x + 160f, r.bottom, intArrayOf(Color.TRANSPARENT, Color.argb(60, 255, 255, 255), Color.TRANSPARENT), null, Shader.TileMode.CLAMP,
        )
        drawRoundRect(r, radius, radius, fill)
    }

    // Soft edges are built from wide faint strokes: blur filters do not work on hardware canvases.
    private fun Canvas.shadow(r: RectF, radius: Float) {
        for (i in 1..7) {
            fill.reset(Color.argb(14, 0, 0, 0))
            val o = RectF(r).apply { inset(-i * 5f, -i * 5f); offset(0f, 16f) }
            drawRoundRect(o, radius + i * 5f, radius + i * 5f, fill)
        }
    }

    private fun Canvas.glowFrame(r: RectF, radius: Float) {
        if (!has(Effect.GLOW)) return
        val strength = 0.35f + 0.65f * pulse
        for (i in 1..7) {
            line.reset(ColorUtils.setAlphaComponent(s.accent, (30 * strength).toInt()), i * 11f)
            drawRoundRect(r, radius, radius, line)
        }
    }

    private fun Canvas.tube(r: RectF, radius: Float, color: Int, glow: Boolean = has(Effect.GLOW)) {
        if (glow) {
            val strength = 0.45f + 0.55f * pulse
            for (i in 1..7) {
                line.reset(ColorUtils.setAlphaComponent(color, (34 * strength).toInt()), 6f + i * 9f)
                drawRoundRect(r, radius, radius, line)
            }
        }
        line.reset(color, 9f)
        drawRoundRect(r, radius, radius, line)
        line.reset(ColorUtils.blendARGB(color, Color.WHITE, 0.75f), 4f)
        drawRoundRect(r, radius, radius, line)
    }

    private fun Canvas.glowText(value: String, y: Float, size: Float, color: Int) {
        text.style = Paint.Style.STROKE
        text.strokeJoin = Paint.Join.ROUND
        for (i in 1..5) {
            text.strokeWidth = i * 9f
            label(value, 540f, y, 940f, size, ColorUtils.setAlphaComponent(color, (16 + 20 * pulse).toInt()), center = true)
        }
        text.style = Paint.Style.FILL
    }

    private fun Canvas.reflection(r: RectF, radius: Float) {
        if (!has(Effect.REFLECTION)) return
        val height = r.height() * 0.28f
        val area = RectF(r.left, r.bottom + 14f, r.right, r.bottom + 14f + height)
        val layer = saveLayer(area, null)
        withSave {
            scale(1f, -1f, 0f, r.bottom + 7f)
            photo(r, radius)
        }
        fill.reset(Color.BLACK)
        fill.shader = LinearGradient(0f, area.top, 0f, area.bottom, Color.argb(95, 0, 0, 0), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        fill.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        // On a tilted frame the layer is larger than the area, so the fade has to cover all of it.
        drawPaint(fill)
        fill.xfermode = null
        restoreToCount(layer)
    }

    private fun Canvas.backdrop(top: Int, bottom: Int) {
        val warm = if (has(Effect.GRADIENT)) shiftHue(top, 18f * wave(1)) else top
        vertical(warm, bottom)
    }

    private fun Canvas.vertical(top: Int, bottom: Int) {
        fill.reset(Color.BLACK)
        fill.shader = LinearGradient(0f, 0f, 0f, h, top, bottom, Shader.TileMode.CLAMP)
        drawRect(0f, 0f, 1080f, h, fill)
    }

    private fun Canvas.radial(x: Float, y: Float, r: Float, color: Int) {
        fill.reset(Color.BLACK)
        fill.shader = RadialGradient(x, y, r, color, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        drawRect(0f, 0f, 1080f, h, fill)
    }

    /** Two slow pools of colour. */
    private fun Canvas.drift() {
        if (!has(Effect.GRADIENT)) return
        radial(300f + 260f * wave(1), h * 0.3f, 760f, ColorUtils.setAlphaComponent(s.accent, 60))
        radial(780f - 260f * wave(1), h * 0.75f, 760f, ColorUtils.setAlphaComponent(shiftHue(s.accent, 40f), 60))
    }

    private fun Canvas.particles(color: Int = Color.WHITE) {
        if (!has(Effect.PARTICLES)) return
        for (d in dots) {
            val y = ((d[1] - t / swing * d[3]) % 1f + 1f) % 1f
            fill.reset(ColorUtils.setAlphaComponent(color, (70 + 70 * wave(3, d[4])).toInt()))
            drawCircle(d[0] * 1080f + 24f * wave(1, d[4]), y * h, d[2] * (0.8f + 0.4f * pulse), fill)
        }
    }

    /** Kept, because a new weight of a font costs about as much memory as its file, and every picture switches weights several times. */
    private val faces = HashMap<Pair<StudioFont, Boolean>, Typeface>()

    private fun typeface(bold: Boolean) {
        text.typeface = faces.getOrPut(s.font to bold) {
            Paint().run {
                typeface = ResourcesCompat.getFont(context, s.font.res)
                if (s.font.variable) fontVariationSettings = "'wght' ${if (bold) 700 else 500}"
                typeface
            }
        }
    }

    private fun Canvas.label(
        value: String, x: Float, y: Float, maxWidth: Float, size: Float, color: Int,
        bold: Boolean = false, center: Boolean = false, end: Boolean = false,
    ) {
        if (value.isEmpty()) return
        typeface(bold)
        text.color = color
        text.textSize = size
        val width = text.measureText(value)
        if (width > maxWidth) text.textSize = size * max(0.6f, maxWidth / width)
        text.textAlign = if (center) Paint.Align.CENTER else if (end) Paint.Align.RIGHT else Paint.Align.LEFT
        drawText(TextUtils.ellipsize(value, text, maxWidth, TextUtils.TruncateAt.END).toString(), x, y, text)
    }
}

/** For a song without a cover: a colour of its own with four bars. */
internal fun blankCover(color: Int): Bitmap {
    val out = Bitmap.createBitmap(480, 480, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    Canvas(out).apply {
        paint.shader = LinearGradient(0f, 0f, 480f, 480f, ColorUtils.blendARGB(shiftHue(color, 24f), Color.WHITE, 0.16f), shiftHue(color, -24f), Shader.TileMode.CLAMP)
        drawPaint(paint)
        paint.shader = null
        paint.color = Color.argb(190, 255, 255, 255)
        intArrayOf(110, 220, 160, 80).forEachIndexed { i, tall -> drawRoundRect(112f + i * 72f, 240f - tall / 2f, 152f + i * 72f, 240f + tall / 2f, 20f, 20f, paint) }
    }
    return out
}

private fun shiftHue(color: Int, degrees: Float): Int {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(color, hsl)
    hsl[0] = (hsl[0] + degrees + 360f) % 360f
    return ColorUtils.HSLToColor(hsl)
}

/** The strongest colour of a picture, never so light or dark that white text stops being readable on it. */
fun dominantColor(source: Bitmap): Int {
    val small = source.scale(12, 12)
    val hsl = FloatArray(3)
    var best = floatArrayOf(0f, 0f, 0.3f)
    var score = -1f
    for (x in 0 until 12) for (y in 0 until 12) {
        ColorUtils.colorToHSL(small[x, y], hsl)
        val value = hsl[1] * (1f - abs(hsl[2] - 0.5f) * 1.6f)
        if (value > score) { score = value; best = hsl.copyOf() }
    }
    best[1] = best[1].coerceAtMost(0.55f)
    best[2] = best[2].coerceIn(0.22f, 0.36f)
    return ColorUtils.HSLToColor(best)
}

/** Three box blurs on a tiny copy look like a wide soft blur once stretched over the page. */
private fun blurred(source: Bitmap): Bitmap {
    val w = 90
    val hh = max(1, 90 * source.height / source.width)
    val small = source.scale(w, hh).copy(Bitmap.Config.ARGB_8888, true)
    var a = IntArray(w * hh)
    var b = IntArray(w * hh)
    small.getPixels(a, 0, w, 0, 0, w, hh)
    val r = 3
    fun pass(index: (Int, Int) -> Int, outer: Int, inner: Int) {
        for (o in 0 until outer) for (i in 0 until inner) {
            var red = 0; var green = 0; var blue = 0
            for (k in -r..r) {
                val c = a[index(o, (i + k).coerceIn(0, inner - 1))]
                red += Color.red(c); green += Color.green(c); blue += Color.blue(c)
            }
            b[index(o, i)] = Color.rgb(red / (2 * r + 1), green / (2 * r + 1), blue / (2 * r + 1))
        }
        val swap = a; a = b; b = swap
    }
    repeat(3) {
        pass({ o, i -> o * w + i }, hh, w)
        pass({ o, i -> i * w + o }, w, hh)
    }
    small.setPixels(a, 0, w, 0, 0, w, hh)
    return small
}
