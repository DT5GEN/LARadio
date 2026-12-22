package app.smradio.playback

import androidx.media3.common.Format
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import app.smradio.debug.DebugLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A stuttering recording (22.12): the log names the song, the decoder and the way out, and asks for another decoder. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PlaybackAnalyticsLogTest {
    private val series = mutableListOf<String>()
    private val log = PlaybackAnalyticsLog({ "Bluetooth" }, { mime, decoder -> series += "$mime $decoder" }) { "rec:1 «Song»" }
    private val time = AnalyticsListener.EventTime(0, Timeline.EMPTY, 0, null, 0, Timeline.EMPTY, 0, null, 0, 0)

    @Test fun `three jumps ask for another decoder, all are in the log with the song`() {
        log.onAudioInputFormatChanged(time, Format.Builder().setSampleMimeType("audio/mpeg").setSampleRate(44_100).setChannelCount(2).build(), null)
        log.onAudioDecoderInitialized(time, "c2.sec.mp3.decoder", 0, 20)
        repeat(3) { log.onAudioSinkError(time, AudioSink.UnexpectedDiscontinuityException(1_208_980, 1_000_000)) }
        assertEquals(listOf("audio/mpeg c2.sec.mp3.decoder"), series)
        log.onSongOver("rec:1 «Song»")
        val said = DebugLog.recent(50).map { it.msg }.filter { "звук теряется" in it }
        assertEquals(2, said.size)
        assertTrue(said.all { "rec:1 «Song»" in it && "c2.sec.mp3.decoder" in it && "Bluetooth" in it })
        assertTrue(said.any { "кадров ≈ 16" in it })
    }
}
