package app.smradio.playback

import app.smradio.data.Station
import app.smradio.data.Stream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamSelectorTest {
    private fun stream(url: String, quality: String) = Stream(url = url, quality = quality)
    private fun station(vararg streams: Stream) = Station(id = "s", name = "S", streams = streams.toList())
    private fun urls(s: Station, pref: QualityPref) = StreamSelector.order(s, pref).map { it.url }

    private val mixed = station(stream("low", "low"), stream("high", "high"), stream("mid", "medium"))

    @Test fun `high preference starts with the best stream and falls back downwards`() =
        assertEquals(listOf("high", "mid", "low"), urls(mixed, QualityPref.HIGH))

    @Test fun `low preference starts with the lightest stream`() =
        assertEquals(listOf("low", "mid", "high"), urls(mixed, QualityPref.LOW))

    @Test fun `medium preference puts the extremes after the middle`() =
        assertEquals("mid", urls(mixed, QualityPref.MEDIUM).first())

    @Test fun `equal quality keeps catalog order`() {
        val s = station(stream("a", "medium"), stream("b", "medium"), stream("c", "medium"))
        assertEquals(listOf("a", "b", "c"), urls(s, QualityPref.HIGH))
    }

    @Test fun `unknown quality counts as the lowest`() =
        assertEquals("x", urls(station(stream("x", "weird"), stream("m", "medium")), QualityPref.LOW).first())

    @Test fun `a station without streams gives an empty list`() =
        assertTrue(urls(station(), QualityPref.HIGH).isEmpty())
}
