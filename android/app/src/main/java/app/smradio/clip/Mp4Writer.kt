package app.smradio.clip

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

/** Sound packed as AAC, held in the memory: a minute is a megabyte and a half. */
internal class PackedSound(val format: MediaFormat, private val packets: List<Packet>) {
    class Packet(val bytes: ByteArray, val us: Long, val flags: Int)

    /** Writes what is before [us], beginning with the packet [from]; returns where to go on. */
    fun write(into: MediaMuxer, track: Int, from: Int, us: Long): Int {
        var i = from
        val info = MediaCodec.BufferInfo()
        while (i < packets.size && packets[i].us <= us) {
            val p = packets[i++]
            info.set(0, p.bytes.size, p.us, p.flags)
            into.writeSampleData(track, ByteBuffer.wrap(p.bytes), info)
        }
        return i
    }

    companion object {
        private const val BITS = 192_000

        fun of(pcm: Pcm, alive: () -> Boolean = { true }): PackedSound {
            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            try {
                codec.configure(
                    MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, pcm.rate, 2).apply {
                        setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                        setInteger(MediaFormat.KEY_BIT_RATE, BITS)
                    },
                    null, null, MediaCodec.CONFIGURE_FLAG_ENCODE,
                )
                codec.start()
                val packets = ArrayList<Packet>()
                var format: MediaFormat? = null
                val info = MediaCodec.BufferInfo()
                var some = ShortArray(0)
                var at = 0
                var ended = false
                while (alive()) {
                    if (!ended) {
                        val i = codec.dequeueInputBuffer(0)
                        if (i >= 0) {
                            val b = codec.getInputBuffer(i)!!.order(ByteOrder.nativeOrder())
                            val n = min(b.remaining() / 4, pcm.frames - at)
                            if (some.size < n * 2) some = ShortArray(n * 2)
                            pcm.read(at, some, n)
                            b.asShortBuffer().put(some, 0, n * 2)
                            ended = at + n >= pcm.frames
                            codec.queueInputBuffer(i, 0, n * 4, at * 1_000_000L / pcm.rate, if (ended) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                            at += n
                        }
                    }
                    val o = codec.dequeueOutputBuffer(info, 5_000)
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) format = codec.outputFormat
                    if (o < 0) continue
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        val bytes = ByteArray(info.size)
                        codec.getOutputBuffer(o)!!.apply { position(info.offset); get(bytes) }
                        packets += Packet(bytes, info.presentationTimeUs, info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv())
                    }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
                return PackedSound(requireNotNull(format) { "no sound was packed" }, packets)
            } finally {
                try { codec.stop() } catch (_: Exception) {}
                codec.release()
            }
        }
    }
}

/** An MP4 file: the picture as it comes, the ready [sound] laid between it. */
internal class Mp4Writer(file: File, private val sound: PackedSound?) {
    private val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private var picture = -1
    private var voice = -1
    private var told = 0
    var frames = 0
        private set

    /** [format]: of the picture; null: only a sound. */
    fun begin(format: MediaFormat?) {
        if (format != null) picture = muxer.addTrack(format)
        if (sound != null) voice = muxer.addTrack(sound.format)
        muxer.start()
    }

    fun frame(data: ByteBuffer, info: MediaCodec.BufferInfo) {
        if (sound != null) told = sound.write(muxer, voice, told, info.presentationTimeUs)
        muxer.writeSampleData(picture, data, info)
        frames++
    }

    fun end() {
        sound?.write(muxer, voice, told, Long.MAX_VALUE)
        muxer.stop()
        muxer.release()
    }

    /** It will not be finished. */
    fun drop() { try { muxer.release() } catch (_: Exception) {} }

    companion object {
        fun soundOnly(pcm: Pcm, file: File, alive: () -> Boolean) = Mp4Writer(file, PackedSound.of(pcm, alive)).run { begin(null); end() }
    }
}
