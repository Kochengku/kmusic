package com.kmusic.app.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The model reads and answers pictures of this size. */
private const val SIDE = 256

/** The people of a photo without what is behind them, or null when nobody is in it. The photo never leaves the phone. */
fun cutOut(context: Context, photo: Bitmap): Bitmap? {
    val pixels = IntArray(SIDE * SIDE)
    photo.scale(SIDE, SIDE).getPixels(pixels, 0, SIDE, 0, 0, SIDE, SIDE)
    fun floats(n: Int) = ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder())
    val input = floats(pixels.size * 3)
    for (p in pixels) { input.putFloat(Color.red(p) / 255f); input.putFloat(Color.green(p) / 255f); input.putFloat(Color.blue(p) / 255f) }
    val output = floats(pixels.size)
    val bytes = context.assets.open("selfie.tflite").use { it.readBytes() }
    Interpreter(ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes)).use { it.run(input.rewind(), output) }
    output.rewind()
    // Doubtful spots become fully one or the other; only a narrow soft edge stays.
    for (i in pixels.indices) pixels[i] = Color.argb((((output.getFloat() - 0.3f) / 0.45f).coerceIn(0f, 1f) * 255).toInt(), 0, 0, 0)
    if (pixels.count { Color.alpha(it) > 127 } < pixels.size / 100) return null
    val mask = Bitmap.createBitmap(pixels, SIDE, SIDE, Bitmap.Config.ARGB_8888)
    return createBitmap(photo.width, photo.height).also {
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val all = RectF(0f, 0f, photo.width.toFloat(), photo.height.toFloat())
        Canvas(it).apply {
            drawBitmap(mask, null, all, paint)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            drawBitmap(photo, null, all, paint)
        }
    }
}
