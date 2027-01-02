package com.kmusic.app.studio

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.view.Surface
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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

enum class Format(val label: String, val mime: String, val ext: String) {
    PNG("PNG", "image/png", "png"), JPG("JPG", "image/jpeg", "jpg"), MP4("Video MP4", "video/mp4", "mp4"),
    /** Galleries look for this ending. */
    LIVE("Foto Live", "image/jpeg", "MP.jpg");

    val moves get() = this == MP4 || this == LIVE
}

/** A picture shows the design while a line is fully there, not between two lines. */
fun StudioSpec.stillAt(): Float {
    // The lyric video comes out of the dark first.
    val begin = if (template == Template.LYRIC_VIDEO) 2_000L else 0L
    val first = lyrics.indices.firstOrNull { lyrics[it].text.isNotEmpty() && (lyrics.getOrNull(it + 1)?.at ?: Long.MAX_VALUE) > begin } ?: return maxOf(1.6f, begin / 1000f)
    return (maxOf(lyrics[first].at, begin) + (lyrics.getOrNull(first + 1)?.at ?: (seconds * 1000L))) / 2000f
}

suspend fun exportImage(renderer: StudioRenderer, spec: StudioSpec, seconds: Float, format: Format, out: File) =
    withContext(Dispatchers.Default) {
        val bitmap = Bitmap.createBitmap(spec.shape.width, spec.shape.height, Bitmap.Config.ARGB_8888)
        renderer.draw(Canvas(bitmap), bitmap.width, bitmap.height, seconds, spec)
        out.outputStream().use {
            bitmap.compress(if (format == Format.PNG) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 97, it)
        }
        bitmap.recycle()
    }

/** A whole song would become too big to send with the quality of a short clip. */
fun videoBits(seconds: Int) = if (seconds <= 60) 12_000_000 else if (seconds <= 240) 7_000_000 else 4_500_000

private class Encoder(val codec: MediaCodec, val surface: Surface, val width: Int, val height: Int)

/** Full HD in the better profile where the phone can do that, otherwise the next best. What a phone promises is not always true, so a refusal leads on as well. */
private fun startEncoder(shape: Shape, seconds: Int): Encoder {
    var problem: Exception? = null
    for ((w, high) in listOf(1080 to true, 1080 to false, 720 to false)) {
        val h = shape.height * w / shape.width
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        try {
            val can = codec.codecInfo.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
            val video = can.videoCapabilities!!
            val fits = w == 720 || video.areSizeAndRateSupported(w, h, FPS.toDouble())
            if (fits && (!high || can.profileLevels.any { it.profile == CodecProfileLevel.AVCProfileHigh && it.level >= CodecProfileLevel.AVCLevel4 })) {
                codec.configure(MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, video.bitrateRange.clamp(if (w == 720) videoBits(seconds) / 2 else videoBits(seconds)))
                    setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                    if (high) {
                        setInteger(MediaFormat.KEY_PROFILE, CodecProfileLevel.AVCProfileHigh)
                        setInteger(MediaFormat.KEY_LEVEL, CodecProfileLevel.AVCLevel4)
                        if (Build.VERSION.SDK_INT >= 29) setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0) // frames are numbered in the order they arrive
                    }
                }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                val surface = codec.createInputSurface()
                try {
                    codec.start()
                    return Encoder(codec, surface, w, h)
                } catch (e: IllegalStateException) {
                    surface.release()
                    throw e
                }
            }
        } catch (e: IllegalStateException) { // includes MediaCodec.CodecException
            problem = e
        } catch (e: IllegalArgumentException) {
            problem = e
        }
        codec.release()
    }
    throw IOException("HP ini tidak bisa membuat video", problem)
}

/** One loop, or [seconds] of it beginning at [from], with the sound of its part of the song when there is any. Frames are drawn by the GPU straight into the hardware encoder. */
suspend fun exportVideo(renderer: StudioRenderer, spec: StudioSpec, sound: Sound?, out: File, from: Float = 0f, seconds: Int = spec.seconds, onProgress: (Float) -> Unit) =
    withContext(Dispatchers.Default) {
        val frames = seconds * FPS
        val encoder = startEncoder(spec.shape, seconds)
        val codec = encoder.codec
        val surface = encoder.surface
        val muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1
        var voice = -1
        var written = 0
        val info = MediaCodec.BufferInfo()

        fun drain(toEnd: Boolean) {
            while (true) {
                val i = codec.dequeueOutputBuffer(info, if (toEnd) 2_000_000 else 0)
                when {
                    i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        track = muxer.addTrack(codec.outputFormat)
                        if (sound != null) voice = muxer.addTrack(sound.format)
                        muxer.start()
                    }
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
            try {
                for (frame in 0 until frames) {
                    ensureActive()
                    val canvas = surface.lockHardwareCanvas()
                    try {
                        renderer.draw(canvas, encoder.width, encoder.height, from + frame / FPS.toFloat(), spec)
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
            sound?.pieces?.forEach { (at, bytes) ->
                info.set(0, bytes.size, at, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                muxer.writeSampleData(voice, ByteBuffer.wrap(bytes), info)
            }
            muxer.stop()
        } finally {
            codec.release()
            muxer.release()
        }
    }

/** A photo that moves and sounds when it is held, with its still moment in the middle. */
suspend fun exportLive(renderer: StudioRenderer, spec: StudioSpec, voice: Pcm?, out: File, onProgress: (Float) -> Unit) = withContext(Dispatchers.Default) {
    val still = spec.stillAt()
    val length = spec.liveLength
    val from = (still - length / 2f).coerceIn(0f, (spec.seconds - length).toFloat())
    val clip = File(out.path + ".mp4")
    try {
        exportVideo(renderer, spec, voice?.cut(from, length)?.toAac(), clip, from, length, onProgress)
        exportImage(renderer, spec, still, Format.JPG, out)
        out.writeBytes(livePhoto(out.readBytes(), clip.readBytes(), ((still - from) * 1_000_000).toLong()))
    } finally {
        clip.delete()
    }
}

/**
 * Joins a JPEG and an MP4 into a Motion Photo 1.0 (developer.android.com/media/platform/motion-photo-format). The MicroVideo fields are for
 * older galleries, the blocks around the video are Samsung's own way to say the same.
 */
fun livePhoto(still: ByteArray, video: ByteArray, stillUs: Long): ByteArray {
    fun block(id: Int, name: String) = ByteBuffer.allocate(8 + name.length).order(ByteOrder.LITTLE_ENDIAN).put(byteArrayOf(0, 0, id.toByte(), 0x0A)).putInt(name.length).put(name.toByteArray()).array()
    val head = block(0x30, "MotionPhoto_Data")
    val version = block(0x31, "MotionPhoto_Version") + "mpv3".toByteArray()
    val index = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).put("SEFH".toByteArray()).putInt(107).putInt(2)
        .put(head, 0, 4).putInt(head.size + video.size + version.size).putInt(head.size + video.size)
        .put(version, 0, 4).putInt(version.size).putInt(version.size)
        .putInt(36).put("SEFT".toByteArray()).array()
    val length = video.size + version.size + index.size // counted from the end of the file
    val xmp = """<x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"><rdf:Description rdf:about=""
 xmlns:GCamera="http://ns.google.com/photos/1.0/camera/" xmlns:Container="http://ns.google.com/photos/1.0/container/" xmlns:Item="http://ns.google.com/photos/1.0/container/item/"
 GCamera:MotionPhoto="1" GCamera:MotionPhotoVersion="1" GCamera:MotionPhotoPresentationTimestampUs="$stillUs"
 GCamera:MicroVideo="1" GCamera:MicroVideoVersion="1" GCamera:MicroVideoOffset="$length" GCamera:MicroVideoPresentationTimestampUs="$stillUs">
<Container:Directory><rdf:Seq>
<rdf:li rdf:parseType="Resource"><Container:Item Item:Mime="image/jpeg" Item:Semantic="Primary" Item:Length="0" Item:Padding="${head.size}"/></rdf:li>
<rdf:li rdf:parseType="Resource"><Container:Item Item:Mime="video/mp4" Item:Semantic="MotionPhoto" Item:Length="$length" Item:Padding="0"/></rdf:li>
</rdf:Seq></Container:Directory></rdf:Description></rdf:RDF></x:xmpmeta>"""
    val body = "http://ns.adobe.com/xap/1.0/\u0000$xmp".toByteArray()
    val segment = ByteBuffer.allocate(4).putShort(0xFFE1.toShort()).putShort((body.size + 2).toShort()).array() + body
    return still.copyOf(2) + segment + still.copyOfRange(2, still.size) + head + video + version + index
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

/** Decoded sound of one part of a song; the channels take turns in [data]. */
class Pcm(val rate: Int, val channels: Int, val data: ShortArray)

fun Pcm.cut(from: Float, seconds: Int): Pcm? {
    val start = (from * rate).toInt() * channels
    val end = minOf(data.size, start + seconds * rate * channels)
    return if (start >= end) null else Pcm(rate, channels, data.copyOfRange(start, end))
}

/** Loudness 30 times a second scaled to 0..1, so frames can move with the real music. */
fun Pcm.envelope(): FloatArray? {
    val step = rate * channels / FPS
    return normalise(List(data.size / step) { f ->
        var sum = 0.0
        for (i in f * step until (f + 1) * step) sum += (data[i] / 32768.0).let { it * it }
        sqrt(sum / step).toFloat()
    })
}

/** Null when the address cannot be read or the song ends before this part. */
suspend fun loadPart(context: Context, track: Track, startMs: Long, seconds: Int): Pcm? = runInterruptible(Dispatchers.IO) {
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
        val info = MediaCodec.BufferInfo()
        var out: ShortArray? = null
        var rate = 0
        var channels = 0
        var float = false
        var filled = 0
        var inputDone = false
        while (out == null || filled < out.size) {
            if (Thread.interrupted()) throw InterruptedException()
            if (!inputDone) codec.dequeueInputBuffer(10_000).takeIf { it >= 0 }?.let { i ->
                val size = extractor.readSampleData(codec.getInputBuffer(i)!!, 0)
                inputDone = size < 0
                codec.queueInputBuffer(i, 0, size.coerceAtLeast(0), extractor.sampleTime.coerceAtLeast(0), if (inputDone) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                extractor.advance()
            }
            val o = codec.dequeueOutputBuffer(info, 10_000)
            if (o < 0) continue
            if (out == null) {
                val pcm = codec.outputFormat
                rate = pcm.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                channels = pcm.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                float = pcm.containsKey(MediaFormat.KEY_PCM_ENCODING) && pcm.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                out = ShortArray(rate * channels * seconds)
            }
            val all = out
            val buffer = codec.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
            buffer.position(info.offset).limit(info.offset + info.size)
            if (float) buffer.asFloatBuffer().let { while (it.hasRemaining() && filled < all.size) all[filled++] = (it.get() * 32767).toInt().coerceIn(-32768, 32767).toShort() }
            else buffer.asShortBuffer().let { val n = minOf(it.remaining(), all.size - filled); it.get(all, filled, n); filled += n }
            codec.releaseOutputBuffer(o, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
        if (out == null || filled == 0) null else Pcm(rate, channels, if (filled == out.size) out else out.copyOf(filled))
    } catch (_: IOException) {
        null
    } catch (_: IllegalStateException) { // includes MediaCodec.CodecException
        null
    } catch (_: OutOfMemoryError) { // a whole song on a small phone
        null
    } finally {
        codec?.release()
        extractor.release()
    }
}

/** Sound ready for an MP4: pieces of AAC with their time in microseconds. */
class Sound(val format: MediaFormat, val pieces: List<Pair<Long, ByteArray>>)

/** The first and last moment are faded, because a cut through a wave is heard as a click. */
fun Pcm.fadedAt(i: Int): Short {
    val edge = rate * channels / 8
    return (data[i] * (minOf(i, data.size - 1 - i).toFloat() / edge).coerceAtMost(1f)).toInt().toShort()
}

fun Pcm.toAac(): Sound {
    val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
    try {
        codec.configure(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 96_000 * channels)
        }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        val info = MediaCodec.BufferInfo()
        val pieces = mutableListOf<Pair<Long, ByteArray>>()
        var format: MediaFormat? = null
        var at = 0
        var inputDone = false
        var idle = 0
        while (true) {
            if (!inputDone) codec.dequeueInputBuffer(10_000).takeIf { it >= 0 }?.let { i ->
                val room = codec.getInputBuffer(i)!!.order(ByteOrder.nativeOrder()).asShortBuffer()
                val n = minOf(room.remaining() / channels * channels, data.size - at)
                for (k in at until at + n) room.put(fadedAt(k))
                inputDone = n == 0
                codec.queueInputBuffer(i, 0, n * 2, at / channels * 1_000_000L / rate, if (inputDone) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                at += n
            }
            val o = codec.dequeueOutputBuffer(info, 10_000)
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) format = codec.outputFormat
            if (o < 0) { if (++idle > 500) throw IOException("Encoder suara berhenti merespons"); continue }
            idle = 0
            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0)
                pieces += info.presentationTimeUs to ByteArray(info.size).also { codec.getOutputBuffer(o)!!.run { position(info.offset); get(it) } }
            codec.releaseOutputBuffer(o, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
        return Sound(format ?: throw IOException("Encoder suara tidak menjawab"), pieces)
    } finally {
        codec.release()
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
