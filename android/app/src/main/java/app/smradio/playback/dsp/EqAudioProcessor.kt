package app.smradio.playback.dsp

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import app.smradio.debug.DebugLog
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * The 5-band equalizer ([EqChain]) on decoded 16-bit PCM, inside ExoPlayer's audio pipeline. Switched off, at zero or
 * while the listener compares, the sound passes untouched; between the two it slides for a moment, without a click.
 * The log has a line about how it works at the start of a sound and after every change: on another phone it is the only way to know.
 */
@OptIn(UnstableApi::class)
class EqAudioProcessor(private val controller: EqController, private val meter: SoundMeter? = null) : BaseAudioProcessor() {
    private var channels = 0
    private var sampleRate = 0
    private var chain: EqChain? = null
    private var applied: FloatArray? = null
    private var frame = DoubleArray(2)
    /** 0: the sound as it came, 1: through the equalizer */
    private var wet = 0.0
    private var slide = 1.0

    private var started = false
    private var said = ""
    private var saying = ""
    private var now = ""
    private var seenOn = false
    private var seenGains: FloatArray? = null
    /** frames until the changed settings are logged: a moved fader sends many of them */
    private var untilSaid = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            DebugLog.w("Eq", "эквалайзер не работает: звук не 16 бит (кодировка ${inputAudioFormat.encoding}), ${inputAudioFormat.sampleRate} Гц")
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    /** Also the first moment of a new format: what was before it has been played through the old filters. */
    override fun onFlush() {
        val f = inputAudioFormat
        if (f.encoding != C.ENCODING_PCM_16BIT) return
        if (chain == null || channels != f.channelCount || sampleRate != f.sampleRate) {
            channels = f.channelCount
            sampleRate = f.sampleRate
            chain = EqChain(channels, sampleRate)
            applied = null
            frame = DoubleArray(channels)
            slide = 1.0 / (SLIDE_S * sampleRate)
        }
        // another station may sound the same: it has its own line in the log
        started = false
        chain?.reset()
        wet = if (wanted()) 1.0 else 0.0
    }

    private fun wanted() = controller.enabled && !controller.comparing && controller.gains.any { it != 0f }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        val eq = chain
        val on = wanted()
        if (channels > 0) meter?.before(inputBuffer, channels)
        say(size / (2 * channels.coerceAtLeast(1)))
        if (eq == null || (!on && wet == 0.0)) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        // a preset set back to zero slides out through the last filters
        val gains = controller.gains
        if (gains !== applied && (on || applied == null)) { applied = gains; eq.set(gains) }
        if (wet == 0.0) eq.reset()
        repeat(size / (2 * channels)) {
            val at = inputBuffer.position()
            for (ch in 0 until channels) frame[ch] = inputBuffer.getShort() / FULL
            eq.process(frame)
            if (eq.full) meter?.noRoom(it)
            wet = if (on) minOf(1.0, wet + slide) else maxOf(0.0, wet - slide)
            for (ch in 0 until channels) {
                val dry = inputBuffer.getShort(at + 2 * ch) / FULL
                out.putShort(((dry + (frame[ch] - dry) * wet) * FULL).roundToInt().coerceIn(-32_768, 32_767).toShort())
            }
        }
        out.put(inputBuffer) // leftover bytes of an incomplete frame, normally none
        out.flip()
    }

    /** Called for every buffer on the sound thread: the text is put together only when the settings have changed. */
    private fun say(frames: Int) {
        val on = controller.enabled
        val gains = controller.gains
        if (started && said == saying && on == seenOn && gains === seenGains) return
        if (!started || on != seenOn || gains !== seenGains) {
            seenOn = on
            seenGains = gains
            now = "${if (on) "вкл" else "выкл"} · ${describe(gains)}"
        }
        if (!started) { started = true; said = ""; saying = now; untilSaid = 0 }
        else if (now != saying) { saying = now; untilSaid = sampleRate }
        if (saying == said) return
        untilSaid -= frames
        if (untilSaid > 0) return
        said = saying
        DebugLog.i("Eq", "эквалайзер $said · $sampleRate Гц, $channels кан, 16 бит · обработчик в цепочке работает")
    }

    private fun describe(gains: FloatArray): String =
        if (gains.all { it == 0f }) "всё на нуле, звук не меняется"
        else EQ_BANDS.indices.joinToString(" ") { "${EQ_BANDS[it].hzAt(sampleRate).roundToInt()}:${"%+.1f".format(java.util.Locale.US, gains[it])}" }

    override fun onReset() {
        chain = null
        applied = null
    }

    private companion object {
        const val FULL = 32_768.0
        const val SLIDE_S = 0.02
    }
}
