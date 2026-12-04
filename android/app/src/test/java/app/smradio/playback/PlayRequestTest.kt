package app.smradio.playback

import app.smradio.data.Station
import app.smradio.data.Stream
import app.smradio.playback.rec.Recording
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a play request from a screen, the car or a voice assistant turns into (moved out of PlaybackService, D-130):
 * saved songs, stations with their best stream, a voice request found by name; the chosen item found again by id.
 */
class PlayRequestTest {
    private val power = Station("kpwr", "POWER 106", frequency = "105.9 FM", streams = listOf(Stream("https://lo/kpwr", bitrate = 32, quality = "low"), Stream("https://hi/kpwr", bitrate = 128, quality = "high")))
    private val real = Station("krrl", "REAL 92.3", frequency = "92.3 FM", streams = listOf(Stream("https://x/krrl")))
    private val silent = Station("dead", "No stream")
    private val song = Recording("r1", "content://1", "a.aac", "Umbrella", "Rihanna", timeMs = 1, sizeBytes = 1, durationSec = 200)

    private fun resolve(vararg asks: PlayRequest.Ask, quality: QualityPref = QualityPref.HIGH) =
        PlayRequest.resolve(asks.toList(), listOf(power, real, silent), listOf(song), quality)

    @Test fun `a station plays its best stream for the quality`() {
        val r = resolve(PlayRequest.Ask("kpwr"))
        assertEquals(listOf(PlayRequest.Entry.Radio(power, "https://hi/kpwr")), r.entries)
        val low = resolve(PlayRequest.Ask("kpwr"), quality = QualityPref.LOW)
        assertEquals("https://lo/kpwr", (low.entries.single() as PlayRequest.Entry.Radio).url)
    }

    @Test fun `a saved song is played from its file`() {
        assertEquals(listOf(PlayRequest.Entry.Saved(song)), resolve(PlayRequest.Ask(MediaIds.recording("r1"))).entries)
    }

    @Test fun `a voice request comes as words and is found by name`() {
        val r = resolve(PlayRequest.Ask("", query = "play real 92.3"))
        assertEquals("krrl", (r.entries.single() as PlayRequest.Entry.Radio).station.id)
        assertEquals(listOf("play real 92.3" to "krrl"), r.voice)
    }

    @Test fun `unknown ids and stations without a stream are dropped and counted`() {
        val r = resolve(PlayRequest.Ask("kpwr"), PlayRequest.Ask("gone"), PlayRequest.Ask("dead"))
        assertEquals(1, r.entries.size)
        assertEquals(2, r.dropped)
    }

    @Test fun `the chosen item is found again by id when the list shifted`() {
        assertEquals(PlayRequest.Pick(1, PlayRequest.Fix.SHIFTED), PlayRequest.pick("krrl", listOf("kpwr", "krrl"), startIndex = 2))
        assertEquals(PlayRequest.Pick(0, PlayRequest.Fix.NONE), PlayRequest.pick("kpwr", listOf("kpwr", "krrl"), startIndex = 0))
    }

    @Test fun `a chosen item missing from the list falls back to the first`() {
        val p = PlayRequest.pick("gone", listOf("kpwr"), startIndex = 0)
        assertEquals(0, p.index)
        assertTrue(p.fix == PlayRequest.Fix.MISSING)
    }
}
