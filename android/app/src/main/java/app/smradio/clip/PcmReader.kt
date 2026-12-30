package app.smradio.clip

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.IOException
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max

/** The sound of a file as numbers. Slow work: not on the main thread; [alive] is asked often, false ends it. */
internal class PcmReader(private val context: Context, private val uri: Uri) {
    /** The sound of [range], at [RATE]. Null: there is no sound in the file. */
    fun read(range: ClipRange, alive: () -> Boolean = { true }): Pcm? {
        var out = ShortArray(0)
        var rate = 0
        var filled = 0
        val found = decode(alive, startUs = range.startMs * 1000) { samples, count, r, channels, us ->
            if (rate == 0) { rate = r; out = ShortArray((range.lengthMs * r / 1000).toInt() * 2) }
            // the decoder begins a little earlier than it is asked to
            val early = ((range.startMs * 1000 - us) * r / 1_000_000).toInt()
            val skip = if (filled == 0 && early > 0) early * channels else 0
            if (skip < count) {
                val piece = if (skip == 0) samples else samples.copyOfRange(skip, count)
                filled += Pcm.stereo(piece, count - skip, channels, out, filled)
            }
            filled < out.size
        }
        if (!found) return null
        return Pcm(rate.takeIf { it > 0 } ?: RATE, out.copyOf(filled)).at(RATE)
    }

    /**
     * The same to be listened to at once: [begin] gets the piece when its first moments are there, the rest comes into it
     * faster than it is played. It has the rate of the file. False: there is no sound.
     */
    fun flow(range: ClipRange, alive: () -> Boolean, begin: (Pcm) -> Unit): Boolean {
        var pcm: Pcm? = null
        var filled = 0
        var begun = false
        decode(alive, startUs = range.startMs * 1000) { samples, count, r, channels, us ->
            val to = pcm ?: Pcm(r, ShortArray((range.lengthMs * r / 1000).toInt() * 2)).also { pcm = it }
            val early = ((range.startMs * 1000 - us) * r / 1_000_000).toInt()
            val skip = if (filled == 0 && early > 0) early * channels else 0
            if (skip < count) filled += Pcm.stereo(if (skip == 0) samples else samples.copyOfRange(skip, count), count - skip, channels, to.samples, filled)
            if (!begun && filled >= minOf(r * 2 * FIRST_MS / 1000, to.samples.size)) { begun = true; to.fadeIn(); begin(to) }
            filled < to.samples.size
        }
        val all = pcm ?: return false
        if (!alive() || filled == 0) return filled > 0
        if (!begun) all.fadeIn()
        all.fadeOut(filled / 2)
        if (!begun) begin(all)
        return true
    }

    /**
     * How loud the file is along its length, in [columns] numbers 0..1; told little by little. A long broadcast is only
     * tried here and there.
     */
    fun loudness(durationMs: Long, columns: Int, alive: () -> Boolean = { true }, /** gets the whole sound besides */ keep: ((rate: Int) -> WholeSong?)? = null, onPart: (FloatArray) -> Unit): FloatArray {
        val out = FloatArray(columns)
        if (durationMs <= 0) return out
        val each = durationMs * 1000.0 / columns
        fun take(samples: ShortArray, count: Int, us: Long) {
            val c = (us / each).toInt()
            if (c !in 0 until columns) return
            var top = 0
            for (i in 0 until count) top = max(top, abs(samples[i].toInt()))
            out[c] = max(out[c], top / 32768f)
        }
        if (durationMs <= WHOLE_MS) {
            var told = 0
            var song: WholeSong? = null
            var asked = false
            decode(alive, 0) { samples, count, rate, channels, us ->
                if (!asked) { asked = true; song = keep?.invoke(rate) }
                song?.put(samples, count, channels, us)
                take(samples, count, us)
                val c = (us / each).toInt()
                if (c >= told + columns / 12) { told = c; onPart(out.copyOf()) }
                true
            }
            if (alive()) song?.over()
        } else decode(alive, 0, hops = { n -> if (n < columns) (n * each).toLong() + 1 else null }) { samples, count, _, _, us -> take(samples, count, us); false }
        return out
    }

    /**
     * [onSound] gets the samples, how many of them, the rate, the channels and the time; false: enough. [hops]: then
     * from another place, by its number. Returns false when there is no sound at all.
     */
    private fun decode(alive: () -> Boolean, startUs: Long, hops: ((Int) -> Long?)? = null, onSound: (ShortArray, Int, Int, Int, Long) -> Boolean): Boolean {
        val source = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            source.setDataSource(context, uri, null)
            val track = (0 until source.trackCount).firstOrNull { source.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return false
            source.selectTrack(track)
            val format = source.getTrackFormat(track)
            val c = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = c
            c.configure(format, null, null, 0)
            c.start()
            var hop = 0
            source.seekTo(hops?.invoke(0) ?: startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var samples = ShortArray(0)
            val info = MediaCodec.BufferInfo()
            var fed = false
            var idle = 0
            while (alive()) {
                if (!fed) {
                    val i = c.dequeueInputBuffer(if (idle > 0) WAIT_US else 0)
                    if (i >= 0) {
                        val n = source.readSampleData(c.getInputBuffer(i)!!, 0)
                        if (n < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true }
                        else { c.queueInputBuffer(i, 0, n, source.sampleTime, 0); source.advance() }
                    }
                }
                val o = c.dequeueOutputBuffer(info, WAIT_US)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    rate = c.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = c.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                }
                if (o < 0) { if (++idle > IDLE_MOST) throw IOException("the decoder is silent"); continue }
                idle = 0
                var more = true
                if (info.size > 0) {
                    val n = info.size / 2
                    if (samples.size < n) samples = ShortArray(n)
                    val b = c.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
                    b.position(info.offset)
                    b.asShortBuffer().get(samples, 0, n)
                    // what comes before the asked place only warms the decoder up
                    val end = info.presentationTimeUs + n.toLong() / channels * 1_000_000 / rate
                    if (end > startUs) more = onSound(samples, n, rate, channels, info.presentationTimeUs)
                }
                val over = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                c.releaseOutputBuffer(o, false)
                if (more && !over) continue
                val next = hops?.invoke(++hop) ?: break
                c.flush()
                fed = false
                source.seekTo(next, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }
            return true
        } finally {
            try { codec?.stop() } catch (_: Exception) {}
            codec?.release()
            source.release()
        }
    }

    companion object {
        /** every video and piece has this rate, whatever the station sends */
        const val RATE = 44_100
        private const val FIRST_MS = 400
        private const val WHOLE_MS = 12 * 60_000L
        private const val WAIT_US = 5_000L
        private const val IDLE_MOST = 1_000
    }
}
