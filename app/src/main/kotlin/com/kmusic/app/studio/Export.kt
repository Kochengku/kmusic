package com.kmusic.app.studio

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import com.kmusic.app.data.Track
import com.kmusic.app.data.isPlayableUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteOrder
import kotlin.math.sqrt

enum class Format(val label: String, val mime: String, val ext: String) {
    PNG("PNG", "image/png", "png"), JPG("JPG", "image/jpeg", "jpg"), MP4("Video MP4", "video/mp4", "mp4"),
}

/** A picture shows the design while a line is fully there, not between two lines. */
fun StudioSpec.stillAt(): Float {
    val first = lyrics.indexOfFirst { it.text.isNotEmpty() }.takeIf { it >= 0 } ?: return 1.6f
    return (lyrics[first].at + (lyrics.getOrNull(first + 1)?.at ?: (seconds * 1000L))) / 2000f
}

suspend fun exportImage(renderer: StudioRenderer, spec: StudioSpec, seconds: Float, format: Format, out: File) =
    withContext(Dispatchers.Default) {
        val bitmap = Bitmap.createBitmap(spec.shape.width, spec.shape.height, Bitmap.Config.ARGB_8888)
        renderer.draw(Canvas(bitmap), bitmap.width, bitmap.height, seconds, spec)
        out.outputStream().use {
            bitmap.compress(if (format == Format.PNG) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 94, it)
        }
        bitmap.recycle()
    }

/** One silent loop at 720p. Frames are drawn by the GPU straight into the hardware encoder. */
suspend fun exportVideo(renderer: StudioRenderer, spec: StudioSpec, out: File, onProgress: (Float) -> Unit) =
    withContext(Dispatchers.Default) {
        val frames = spec.seconds * FPS
        val w = 720
        val h = spec.shape.height * w / spec.shape.width
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 6_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1
        var written = 0
        val info = MediaCodec.BufferInfo()

        fun drain(toEnd: Boolean) {
            while (true) {
                val i = codec.dequeueOutputBuffer(info, if (toEnd) 2_000_000 else 0)
                when {
                    i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> { track = muxer.addTrack(codec.outputFormat); muxer.start() }
                    i == MediaCodec.INFO_TRY_AGAIN_LATER -> if (toEnd) throw IOException("Encoder video berhenti merespons") else return
                    i >= 0 -> {
                        val config = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                        if (!config && info.size > 0) {
                            // Drawing speed varies per phone, so time comes from the frame number and not from the clock.
                            info.presentationTimeUs = written++ * 1_000_000L / FPS
                            muxer.writeSampleData(track, codec.getOutputBuffer(i)!!, info)
                        }
                        codec.releaseOutputBuffer(i, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                    }
                }
            }
        }

        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = codec.createInputSurface()
            codec.start()
            try {
                for (frame in 0 until frames) {
                    ensureActive()
                    val canvas = surface.lockHardwareCanvas()
                    try {
                        renderer.draw(canvas, w, h, frame / FPS.toFloat(), spec)
                    } finally {
                        surface.unlockCanvasAndPost(canvas)
                    }
                    drain(false)
                    onProgress((frame + 1f) / frames)
                }
                codec.signalEndOfInputStream()
                drain(true)
            } finally {
                surface.release()
            }
            if (written < frames * 9 / 10) throw IOException("Video tidak lengkap ($written dari $frames gambar)")
            muxer.stop()
        } finally {
            codec.release()
            muxer.release()
        }
    }

/** Puts a finished file in the gallery. No storage permission is needed from Android 10 on. */
@RequiresApi(29)
suspend fun saveToGallery(context: Context, file: File, format: Format): Uri = withContext(Dispatchers.IO) {
    val video = format == Format.MP4
    val folder = (if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) + "/Kmusic"
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
        put(MediaStore.MediaColumns.MIME_TYPE, format.mime)
        put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val resolver = context.contentResolver
    val table = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    val uri = resolver.insert(table, values) ?: throw IOException("Galeri tidak bisa ditulis")
    try {
        resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    } catch (e: IOException) {
        resolver.delete(uri, null, null)
        throw e
    }
    uri
}

/** Loudness of one part of the song, 30 values a second scaled to 0..1, so frames can move with the real music. */
suspend fun loadEnvelope(context: Context, track: Track, startMs: Long, seconds: Int): FloatArray? = runInterruptible(Dispatchers.IO) {
    val frames = seconds * FPS
    val url = track.lowUrl.ifEmpty { track.streamUrl }
    if (!isPlayableUrl(url)) return@runInterruptible null
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        if (url.startsWith("content://")) extractor.setDataSource(context, Uri.parse(url), null) else extractor.setDataSource(url)
        val index = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: return@runInterruptible null
        val format = extractor.getTrackFormat(index)
        extractor.selectTrack(index)
        if (startMs > 0) extractor.seekTo(startMs * 1000, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).apply { configure(format, null, null, 0); start() }
        val loud = ArrayList<Float>(frames)
        val info = MediaCodec.BufferInfo()
        var perFrame = 0
        var float = false
        var sum = 0.0
        var count = 0
        var inputDone = false
        while (loud.size < frames) {
            if (Thread.interrupted()) throw InterruptedException()
            if (!inputDone) codec.dequeueInputBuffer(10_000).takeIf { it >= 0 }?.let { i ->
                val size = extractor.readSampleData(codec.getInputBuffer(i)!!, 0)
                inputDone = size < 0
                codec.queueInputBuffer(i, 0, size.coerceAtLeast(0), extractor.sampleTime.coerceAtLeast(0), if (inputDone) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                extractor.advance()
            }
            val o = codec.dequeueOutputBuffer(info, 10_000)
            if (o < 0) continue
            if (perFrame == 0) codec.outputFormat.let {
                perFrame = it.getInteger(MediaFormat.KEY_SAMPLE_RATE) * it.getInteger(MediaFormat.KEY_CHANNEL_COUNT) / FPS
                float = it.containsKey(MediaFormat.KEY_PCM_ENCODING) && it.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
            }
            val buffer = codec.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
            buffer.position(info.offset).limit(info.offset + info.size)
            fun add(v: Double) {
                sum += v * v
                if (++count == perFrame) { loud += sqrt(sum / count).toFloat(); sum = 0.0; count = 0 }
            }
            if (float) buffer.asFloatBuffer().let { while (it.hasRemaining()) add(it.get().toDouble()) }
            else buffer.asShortBuffer().let { while (it.hasRemaining()) add(it.get() / 32768.0) }
            codec.releaseOutputBuffer(o, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
        normalise(loud.take(frames))
    } catch (_: IOException) {
        null
    } catch (_: IllegalStateException) { // includes MediaCodec.CodecException
        null
    } finally {
        codec?.release()
        extractor.release()
    }
}

/** Stretches the quietest to loudest range over 0..1. Null when too short or without any change. */
fun normalise(loud: List<Float>): FloatArray? {
    if (loud.size < FPS) return null
    val low = loud.min()
    val range = loud.max() - low
    if (range < 0.01f) return null
    return FloatArray(loud.size) { (loud[it] - low) / range }
}
