package app.smradio.playback

import app.smradio.data.Station
import app.smradio.data.Stream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** "Play Power 106" from the voice assistant or the car: find the station the listener means. */
class StationSearchTest {
    private fun st(id: String, name: String, freq: String = "WEB", callsign: String? = null, genres: List<String> = emptyList(), playable: Boolean = true) =
        Station(id, name, frequency = freq, callsign = callsign, genres = genres, streams = if (playable) listOf(Stream("https://x/$id")) else emptyList())

    private val stations = listOf(
        st("kpwr", "POWER 106", "105.9 FM", "KPWR", listOf("hiphop")),
        st("krrl", "REAL 92.3", "92.3 FM", "KRRL", listOf("hiphop")),
        st("kroq", "KROQ", "106.7 FM", "KROQ", listOf("rock")),
        st("kjlh", "KJLH Radio Free 102.3", "102.3 FM", "KJLH", listOf("rnb")),
        st("dead", "Power Hits", playable = false),
    )

    @Test fun `by name, whatever the case and the extra words`() {
        assertEquals("kpwr", StationSearch.best("power 106", stations)?.id)
        assertEquals("kpwr", StationSearch.best("Play Power 106 radio", stations)?.id)
        assertEquals("krrl", StationSearch.best("включи real 92.3", stations, words)?.id)
    }

    @Test fun `by frequency or call sign`() {
        assertEquals("kroq", StationSearch.best("106.7", stations)?.id)
        assertEquals("kjlh", StationSearch.best("kjlh", stations)?.id)
        assertEquals("krrl", StationSearch.best("92.3 FM", stations)?.id)
    }

    @Test fun `by genre when no station is named`() =
        assertEquals("kroq", StationSearch.best("rock", stations)?.id)

    @Test fun `stations without a stream are never chosen`() =
        assertEquals("kpwr", StationSearch.best("power", stations)?.id)

    @Test fun `nothing matches, or nothing is asked`() {
        assertNull(StationSearch.best("jazz cafe paris", stations))
        assertNull(StationSearch.best("  ", stations))
    }

    @Test fun `a genre is called in any language of the app`() {
        assertEquals("kroq", StationSearch.best("включи рок", stations, words)?.id)
        assertEquals("kroq", StationSearch.best("play rock", stations, words)?.id)
        assertNull("the words of another language", StationSearch.best("включи джаз", stations, words))
    }

    private val words = StationSearch.Words(setOf("включи"), mapOf("rock" to listOf("Rock", "Рок")))
}
