package app.smradio.ui

import app.smradio.clip.ClipEar
import app.smradio.clip.ClipProblem
import app.smradio.clip.ClipRange
import app.smradio.clip.ClipWorks
import app.smradio.clip.Pcm
import app.smradio.playback.rec.Recording
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** A recording that is heard from any place on while its text is put right (D-255). [tell]: it plays, or why it does not. */
internal class AlongPlay(
    private val works: ClipWorks, private val ear: ClipEar, private val scope: CoroutineScope, private val io: CoroutineDispatcher,
    private val hush: () -> Unit, private val tell: (Boolean, ClipProblem?) -> Unit,
) {
    private var job: Job? = null
    /** where in the recording it stands or was begun from */
    private var at = 0L
    @Volatile private var sounding = false
    private var plays = false

    /** The place of the recording that is heard. */
    fun placeMs(): Long = at + if (sounding) ear.heardMs.coerceAtLeast(0) else 0

    fun place(ms: Long) { at = ms }

    fun begin(rec: Recording, ms: Long) { stop(); at = ms; goOn(rec, 0) }

    /** Goes on, or stops where it is. */
    fun press(rec: Recording) { if (plays) { val now = placeMs(); stop(); at = now } else goOn(rec, 0) }

    fun seek(rec: Recording, ms: Long) {
        val on = plays
        stop()
        at = ms.coerceIn(0, rec.durationSec * 1000L)
        if (on) goOn(rec, SEEK_REST_MS)
    }

    fun stop() {
        job?.cancel()
        sounding = false
        ear.stop()
        said(false)
    }

    private fun said(on: Boolean, problem: ClipProblem? = null) { plays = on; tell(on, problem) }

    private fun goOn(rec: Recording, rest: Long) {
        val songMs = rec.durationSec * 1000L
        if (at > songMs - ClipRange.LEAST_MS / 10) at = 0
        val range = ClipRange(at, (songMs - at).coerceIn(0, ClipRange.MOST_MS))
        job?.cancel()
        said(true)
        job = scope.launch {
            val alive = coroutineContext
            delay(rest)
            hush()
            val first = CompletableDeferred<Pcm?>()
            launch(io) { works.listen(rec, range, { alive.isActive }, first::complete); first.complete(null) }
            val pcm = first.await()
            if (pcm == null) return@launch said(false, ClipProblem.SONG)
            var over = false
            ear.play(pcm) { over = true }
            sounding = true
            var now = placeMs()
            while (!over) { delay(TICK_MS); if (!over) now = placeMs() }
            sounding = false
            at = if (ear.taken) now else range.endMs
            said(false)
        }
    }

    private companion object {
        /** a finger on the bar of the recording is over soon */
        const val SEEK_REST_MS = 150L
        const val TICK_MS = 80L
    }
}
