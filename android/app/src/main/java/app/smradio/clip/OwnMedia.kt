package app.smradio.clip

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import java.io.IOException
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.math.max

/** A video or a photo the listener has chosen; [width], [height]: as it is seen, upright. */
data class OwnMedia(val uri: Uri, val photo: Boolean, val width: Int, val height: Int, val degrees: Int = 0, val durationMs: Long = 0, val sound: Boolean = false) {
    companion object {
        /** Null: neither a video nor a picture this phone can read. */
        fun look(context: Context, uri: Uri): OwnMedia? {
            if (context.contentResolver.getType(uri)?.startsWith("image/") == true) return picture(context, uri, 64)?.let { (_, w, h) -> OwnMedia(uri, true, w, h) }
            val r = MediaMetadataRetriever()
            return try {
                r.setDataSource(context, uri)
                fun n(key: Int) = r.extractMetadata(key)?.toLongOrNull() ?: 0
                val w = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt()
                val h = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt()
                val degrees = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION).toInt()
                val aside = degrees % 180 != 0
                if (w <= 0 || h <= 0) null
                else OwnMedia(uri, false, if (aside) h else w, if (aside) w else h, degrees, n(MediaMetadataRetriever.METADATA_KEY_DURATION), r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != null)
            } catch (_: Exception) {
                null
            } finally {
                r.release()
            }
        }

        /** A still of it for the window, about [size] points. */
        fun still(context: Context, own: OwnMedia, size: Int): Bitmap? {
            if (own.photo) return picture(context, own.uri, size)?.first
            val r = MediaMetadataRetriever()
            return try {
                r.setDataSource(context, own.uri)
                val k = size.toFloat() / max(own.width, own.height)
                if (Build.VERSION.SDK_INT >= 27 && k < 1) r.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, (own.width * k).toInt(), (own.height * k).toInt()) else r.getFrameAtTime(0)
            } catch (_: Exception) {
                null
            } finally {
                r.release()
            }
        }

        /** An upright picture no bigger than it has to be, and its real size. */
        fun picture(context: Context, uri: Uri, size: Int): Triple<Bitmap, Int, Int>? = try {
            if (Build.VERSION.SDK_INT >= 28) {
                var w = 0
                var h = 0
                val b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
                    w = info.size.width; h = info.size.height
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    d.setTargetSampleSize((max(w, h) / size).coerceAtLeast(1))
                }
                Triple(b, w, h)
            } else context.contentResolver.openInputStream(uri)?.use(BitmapFactory::decodeStream)?.let { Triple(it, it.width, it.height) }
        } catch (_: Exception) {
            null
        }
    }
}

/** The pictures of a video one after another, as a texture; around from the beginning when it is over. For the thread of [Gl]. */
internal class OwnFrames(context: Context, private val own: OwnMedia) {
    private val source = MediaExtractor()
    private val codec: MediaCodec
    private val texture = Gl.texture(Gl.OUTSIDE)
    private val picture = SurfaceTexture(texture)
    private val surface = Surface(picture)
    private val ears = HandlerThread("clip-frames").apply { start() }
    private val came = Semaphore(0)
    private val matrix = FloatArray(16)
    private val info = MediaCodec.BufferInfo()
    private var light = OwnPicture.Light.PLAIN
    private var fed = false
    /** the decoded picture that is next, and when it is to be seen */
    private var next = -1
    private var nextUs = 0L
    private var begunUs = 0L
    private var aroundUs = 0L
    private var lastUs = 0L
    private var stepUs = 33_333L
    private var over = false
    private var askedUs = 0L
    private var seen = false

    init {
        picture.setOnFrameAvailableListener({ came.release() }, Handler(ears.looper))
        try {
            source.setDataSource(context, own.uri, null)
            val track = (0 until source.trackCount).first { source.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
            source.selectTrack(track)
            val format = source.getTrackFormat(track)
            light = lightOf(format)
            // it is turned here, not by the decoder: they do it each in its own way. The same with the light of a bright
            // video: asked for the usual one, the decoder of a Samsung made it dark and left a green edge
            format.setInteger(MediaFormat.KEY_ROTATION, 0)
            codec = decoder(format)
        } catch (e: Exception) {
            free()
            throw e
        }
        begunUs = source.sampleTime.coerceAtLeast(0)
    }

    private fun decoder(format: MediaFormat): MediaCodec {
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        // Dolby Vision without its own decoder is an HEVC with more in it
        val c = try { MediaCodec.createDecoderByType(mime) } catch (e: Exception) {
            if (mime != MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION) throw e
            format.setString(MediaFormat.KEY_MIME, MediaFormat.MIMETYPE_VIDEO_HEVC)
            MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_HEVC)
        }
        try { c.configure(format, surface, null, 0); c.start() } catch (e: Exception) { c.release(); throw e }
        return c
    }

    private fun lightOf(f: MediaFormat) = when (if (f.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) f.getInteger(MediaFormat.KEY_COLOR_TRANSFER) else 0) {
        MediaFormat.COLOR_TRANSFER_HLG -> OwnPicture.Light.HLG
        MediaFormat.COLOR_TRANSFER_ST2084 -> OwnPicture.Light.PQ
        else -> OwnPicture.Light.PLAIN
    }

    /** What is seen [us] after the beginning. */
    fun at(us: Long, part: Area, alive: () -> Boolean): OwnPicture {
        if (us < askedUs - 200_000) { if (next >= 0) codec.releaseOutputBuffer(next, false); next = -1; around(); aroundUs = 0; seen = false }
        askedUs = us
        var show = -1
        while (alive()) {
            // a picture in the hand does not live through the turn around: the next one comes a moment later
            if (next < 0) {
                if (over && show >= 0) break
                if (!fetch(alive)) continue
            }
            if (nextUs > us && (seen || show >= 0)) break
            if (show >= 0) codec.releaseOutputBuffer(show, false)
            show = next
            next = -1
            if (nextUs > us) break
        }
        if (show >= 0) {
            codec.releaseOutputBuffer(show, true)
            if (came.tryAcquire(2, TimeUnit.SECONDS)) { picture.updateTexImage(); picture.getTransformMatrix(matrix); seen = true }
        }
        return OwnPicture(texture, outside = true, matrix, own.degrees, part = part, light = light)
    }

    /** Decodes the next picture; false: the video is over and gave none, or it is not wanted any more. */
    private fun fetch(alive: () -> Boolean): Boolean {
        var idle = 0
        while (alive()) {
            if (over) around()
            if (!fed) {
                val i = codec.dequeueInputBuffer(0)
                if (i >= 0) {
                    val n = source.readSampleData(codec.getInputBuffer(i)!!, 0)
                    if (n < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true }
                    else { codec.queueInputBuffer(i, 0, n, source.sampleTime, 0); source.advance() }
                }
            }
            val o = codec.dequeueOutputBuffer(info, 5_000)
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED && codec.outputFormat.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) light = lightOf(codec.outputFormat)
            if (o < 0) { if (++idle > 1_000) throw IOException("the video decoder is silent"); continue }
            idle = 0
            over = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
            if (info.size == 0) { codec.releaseOutputBuffer(o, false); if (!over) continue; if (lastUs == 0L && !seen) throw IOException("a video without pictures"); return false }
            val at = info.presentationTimeUs - begunUs
            if (at > lastUs) stepUs = (at - lastUs).coerceAtMost(200_000)
            lastUs = at
            next = o
            nextUs = aroundUs + at
            return true
        }
        return false
    }

    private fun around() {
        aroundUs += lastUs + stepUs
        lastUs = 0
        source.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        codec.flush()
        fed = false
        over = false
    }

    private fun free() {
        source.release()
        surface.release()
        picture.release()
        ears.quitSafely()
    }

    fun release() {
        try { codec.stop() } catch (_: Exception) {}
        codec.release()
        free()
    }
}
