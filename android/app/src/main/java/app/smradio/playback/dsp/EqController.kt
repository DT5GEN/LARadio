package app.smradio.playback.dsp

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class EqState(val enabled: Boolean = true, val gains: List<Float> = List(EQ_BANDS.size) { 0f }) {
    /** it changes the sound: on, and some fader is moved */
    val works: Boolean get() = enabled && gains.any { it != 0f }
}

/** The equalizer settings the screens change ([EqController]); a fake in the ViewModel tests. */
interface Equalizer {
    val state: StateFlow<EqState>
    fun update(enabled: Boolean, gains: List<Float>)

    /** While [on] the sound is without the equalizer: the listener compares. Not kept. */
    fun compare(on: Boolean)
}

/**
 * Shared equalizer settings. The UI thread writes, the audio thread reads
 * (plain volatile fields, the gains array is replaced as a whole on every change).
 */
class EqController : Equalizer {
    @Volatile var enabled: Boolean = true
        private set

    @Volatile var gains: FloatArray = FloatArray(EQ_BANDS.size)
        private set

    @Volatile var comparing: Boolean = false
        private set

    private val _state = MutableStateFlow(EqState())
    override val state: StateFlow<EqState> = _state

    override fun compare(on: Boolean) { comparing = on }

    override fun update(enabled: Boolean, gains: List<Float>) {
        val fixed = List(EQ_BANDS.size) { gains.getOrElse(it) { 0f }.coerceIn(-12f, 12f) }
        this.gains = fixed.toFloatArray()
        this.enabled = enabled
        _state.value = EqState(enabled, fixed)
    }
}
