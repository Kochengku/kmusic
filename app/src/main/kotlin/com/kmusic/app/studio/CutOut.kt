package com.kmusic.app.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The model reads and answers pictures of this size. */
private const val SIDE = 256

/** How sure the model is, 0..1 for every spot of [area] in the photo. */
class People(private val sure: Bitmap, private val area: Rect) {
    /** The people without what is behind them. [edge] -1..1 follows them wider or closer, [soft] 0..1 softens the line around them. */
    fun cut(photo: Bitmap, edge: Float, soft: Float): Bitmap = createBitmap(photo.width, photo.height).also {
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val middle = 0.675f + 0.25f * edge
        val width = 0.06f + 0.72f * soft
        val none = (middle - width / 2).coerceAtLeast(0.02f)
        val full = (middle + width / 2).coerceAtMost(0.98f)
        val k = 1 / (full - none)
        // The doubt is stretched first and decided afterwards, at the size of the photo; the other way round leaves steps of a few pixels.
        paint.colorFilter = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, k, -none * k * 255)))
        Canvas(it).apply {
            drawBitmap(sure, null, area, paint)
            paint.colorFilter = null
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            drawBitmap(photo, null, RectF(0f, 0f, photo.width.toFloat(), photo.height.toFloat()), paint)
        }
    }
}

/** Looks for people in a photo, or null when nobody is in it. The photo never leaves the phone. */
fun findPeople(context: Context, photo: Bitmap): People? {
    fun floats(n: Int) = ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder())
    val bytes = context.assets.open("selfie.tflite").use { it.readBytes() }
    Interpreter(ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes)).use { model ->
        fun look(area: Rect): FloatArray {
            val pixels = IntArray(SIDE * SIDE)
            Bitmap.createBitmap(photo, area.left, area.top, area.width(), area.height()).scale(SIDE, SIDE).getPixels(pixels, 0, SIDE, 0, 0, SIDE, SIDE)
            val input = floats(pixels.size * 3)
            for (p in pixels) { input.putFloat(Color.red(p) / 255f); input.putFloat(Color.green(p) / 255f); input.putFloat(Color.blue(p) / 255f) }
            val output = floats(pixels.size)
            model.run(input.rewind(), output)
            output.rewind()
            return FloatArray(pixels.size) { output.getFloat() }
        }
        val whole = Rect(0, 0, photo.width, photo.height)
        val first = look(whole)
        val seen = first.indices.filter { first[it] > 0.5f }
        if (seen.size < first.size / 100) return null
        // A second look from close by: the same small picture then holds only the people, so hair and arms come out far better.
        val near = Rect(seen.minOf { it % SIDE }, seen.first() / SIDE, seen.maxOf { it % SIDE } + 1, seen.last() / SIDE + 1)
        val padX = near.width() * 3 / 20 + 2
        val padY = near.height() * 3 / 20 + 2
        val area = Rect(
            (near.left - padX) * photo.width / SIDE, (near.top - padY) * photo.height / SIDE, (near.right + padX) * photo.width / SIDE, (near.bottom + padY) * photo.height / SIDE,
        ).apply { intersect(whole) }
        val second = look(area)
        val good = second.any { it > 0.5f }
        val sure = withoutCrumbs(if (good) second else first, SIDE)
        val mask = Bitmap.createBitmap(IntArray(sure.size) { Color.argb((sure[it] * 255).toInt().coerceIn(0, 255), 0, 0, 0) }, SIDE, SIDE, Bitmap.Config.ARGB_8888)
        return People(mask, if (good) area else whole)
    }
}

/** Takes away the loose bits of background that were mistaken for a person: everything far smaller than the largest part. */
internal fun withoutCrumbs(sure: FloatArray, side: Int): FloatArray {
    val part = IntArray(sure.size)
    val sizes = mutableListOf(0)
    val queue = IntArray(sure.size)
    for (start in sure.indices) if (sure[start] > 0.5f && part[start] == 0) {
        var end = 1
        var at = 0
        queue[0] = start
        part[start] = sizes.size
        while (at < end) {
            val p = queue[at++]
            fun visit(q: Int) { if (sure[q] > 0.5f && part[q] == 0) { part[q] = sizes.size; queue[end++] = q } }
            if (p % side > 0) visit(p - 1)
            if (p % side < side - 1) visit(p + 1)
            if (p >= side) visit(p - side)
            if (p + side < sure.size) visit(p + side)
        }
        sizes += end
    }
    val least = sizes.max() / 10
    return FloatArray(sure.size) { p ->
        // Two pixels around a part belong to its soft edge.
        val near = (-2..2).any { dy -> (-2..2).any { dx ->
            val x = p % side + dx
            val y = p / side + dy
            x in 0 until side && y in 0 until side && part[y * side + x].let { it > 0 && sizes[it] >= least }
        } }
        if (near) sure[p] else 0f
    }
}
