package app.smradio.clip

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.view.Surface

/** H.264 out of what is drawn into [surface]; the packets go to [out]. */
internal class PictureEncoder(private val out: Mp4Writer, bits: Int, width: Int = WIDTH, height: Int = HEIGHT) {
    private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
    private val info = MediaCodec.BufferInfo()
    val surface: Surface
    val name: String get() = codec.name

    init {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bits)
            setInteger(MediaFormat.KEY_FRAME_RATE, SoundMotion.FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
            setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
            setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
        }
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            surface = codec.createInputSurface()
            codec.start()
        } catch (e: Exception) {
            codec.release()
            throw e
        }
    }

    /** Takes what is ready; [end]: nothing more is drawn, everything is waited for. */
    fun drain(end: Boolean = false) {
        if (end) codec.signalEndOfInputStream()
        var idle = 0
        while (true) {
            val o = codec.dequeueOutputBuffer(info, if (end) 10_000 else 0)
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { out.begin(codec.outputFormat); continue }
            if (o < 0) { if (!end) return; check(++idle < 500) { "the encoder is silent" }; continue }
            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                val b = codec.getOutputBuffer(o)!!
                b.position(info.offset); b.limit(info.offset + info.size)
                out.frame(b, info)
            }
            codec.releaseOutputBuffer(o, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
        }
    }

    fun release() {
        try { codec.stop() } catch (_: Exception) {}
        codec.release()
        surface.release()
    }

    companion object {
        const val WIDTH = 1080
        const val HEIGHT = 1920
        /** the drawing stands almost still */
        const val COVER_BITS = 4_000_000
        /** beside a real video in the frame */
        const val VIDEO_BITS = 8_000_000
    }
}
