package app.smradio.playback.dsp

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.util.BitSet

/** Where the bars take their levels from. */
fun interface SoundLevels {
    /** Raises [into] to the loudest of what was heard after [afterUs] and up to [aheadUs] from now; returns the time of the last of it, null: no sound. */
    fun heard(afterUs: Long, aheadUs: Long, into: FloatArray): Long?
}

/** The bars and the player find each other here. */
object SpectrumBus {
    /** Levels for the bars on screen: of the player that plays. */
    @Volatile var levels: SoundLevels = SoundLevels { _, _, _ -> null }

    /** how many screens show the bars now: a new one may come before the old one has gone */
    private val shown = java.util.concurrent.atomic.AtomicInteger()

    fun show() { shown.incrementAndGet() }
    fun hide() { shown.decrementAndGet() }

    /** The app is in the foreground (saves battery: no analysis with the screen off). */
    @Volatile var appForeground = false

    val wanted: Boolean get() = appForeground && shown.get() > 0
}

/**
 * Measures the sound of one player for the bars, only while somebody looks at them. The sound goes: loudness before the
 * equalizer ([before]) -> equalizer -> [tap] -> the buffer of the phone -> ear; [sink] knows what of it is heard now.
 */
@OptIn(UnstableApi::class)
class SoundMeter : SoundLevels {
    private val trail = LevelTrail()
    private val clock = SoundClock()
    private var loudness: Loudness? = null
    private val full = BitSet()
    /** the time of the sound the sink is being given */
    private var comingUs = 0L

    override fun heard(afterUs: Long, aheadUs: Long, into: FloatArray): Long? {
        val now = (clock.nowUs(System.nanoTime()) ?: return null) + aheadUs
        // it was played from another place: what was before is not to be waited for
        trail.loudest(if (afterUs in now - LONG_US..now) afterUs else now - LONG_US, now, into)
        return now
    }

    /** The sound as the station sends it, before the equalizer. */
    fun before(sound: ByteBuffer, channels: Int) {
        full.clear()
        if (!SpectrumBus.wanted) return
        val loudness = loudness ?: return
        val start = sound.position()
        repeat(sound.remaining() / (2 * channels)) { loudness.add(mono(sound, start, it, channels)) }
    }

    /** The equalizer had no room for the frame [at] of this portion. */
    fun noRoom(at: Int) = full.set(at)

    private fun mono(sound: ByteBuffer, start: Int, frame: Int, channels: Int): Double {
        var sum = 0
        for (ch in 0 until channels) sum += sound.getShort(start + (frame * channels + ch) * 2)
        return sum / (channels * 32_768.0)
    }

    /** Passes the sound through unchanged. */
    val tap: AudioProcessor = object : BaseAudioProcessor() {
        private var meter: BandMeter? = null
        private var rate = 0
        private var startUs = 0L
        private var frames = 0L
        private var placed = false
        private var measures = false

        override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
            if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET

        /** Also the first moment of a new format. The sink counts the time anew from the next portion, and so does this. */
        override fun onFlush() {
            placed = false
            measures = false
            val f = inputAudioFormat
            if (f.encoding != C.ENCODING_PCM_16BIT || f.sampleRate == rate) return
            rate = f.sampleRate
            meter = BandMeter(rate, trail)
            loudness = Loudness(rate)
        }

        override fun queueInput(inputBuffer: ByteBuffer) {
            val size = inputBuffer.remaining()
            if (size == 0) return
            val channels = inputAudioFormat.channelCount
            val count = size / (2 * channels)
            if (!placed) { placed = true; startUs = comingUs; frames = 0 }
            val meter = meter
            if (!SpectrumBus.wanted || meter == null) measures = false
            else {
                if (!measures) { measures = true; meter.at(startUs + frames * 1_000_000 / rate) }
                val gain = loudness?.gainDb ?: 0f
                val start = inputBuffer.position()
                for (f in 0 until count) meter.add(mono(inputBuffer, start, f, channels), gain, full[f])
            }
            frames += count
            val out = replaceOutputBuffer(size)
            out.put(inputBuffer)
            out.flip()
        }
    }

    /** Tells this meter what is heard. */
    fun sink(real: AudioSink): AudioSink = object : ForwardingAudioSink(real) {
        override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
            comingUs = maxOf(0, presentationTimeUs)
            return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        }

        override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
            val us = super.getCurrentPositionUs(sourceEnded)
            if (us != AudioSink.CURRENT_POSITION_NOT_SET && SpectrumBus.wanted) clock.at(us, System.nanoTime())
            return us
        }

        override fun play() { super.play(); clock.playing(true, System.nanoTime()) }

        override fun pause() { super.pause(); clock.playing(false, System.nanoTime()) }

        /** Another station or another place. */
        override fun flush() { super.flush(); forget() }

        override fun reset() { super.reset(); forget() }

        private fun forget() { trail.clear(); clock.clear(); loudness?.reset() }
    }

    private companion object {
        /** nobody looked for longer: the sound of this while is enough */
        const val LONG_US = 200_000L
    }
}
