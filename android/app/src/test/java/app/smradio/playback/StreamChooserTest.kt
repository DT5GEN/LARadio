package app.smradio.playback

import app.smradio.data.QualitySetting
import app.smradio.data.Station
import app.smradio.data.Stream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamChooserTest {
    private var setting = QualitySetting.AUTO
    private var slow = false
    private var cap = 0
    private val station = Station(
        "kroq", "KROQ",
        streams = listOf(Stream("https://x/low", quality = "low"), Stream("https://x/high", quality = "high"), Stream("https://x/mid", quality = "medium")),
    )
    private val chooser = StreamChooser({ listOf(station) }, { setting }, { slow }, { cap })

    @Test fun `a fixed setting is the quality`() {
        setting = QualitySetting.LOW
        slow = true
        assertEquals(QualityPref.LOW, chooser.quality())
        setting = QualitySetting.HIGH
        assertEquals(QualityPref.HIGH, chooser.quality())
    }

    @Test fun `auto starts high and one step lower on a slow mobile link`() {
        assertEquals(QualityPref.HIGH, chooser.quality())
        slow = true
        assertEquals(QualityPref.MEDIUM, chooser.quality())
    }

    @Test fun `stalls push auto further down but not below low`() {
        cap = 1
        assertEquals(QualityPref.MEDIUM, chooser.quality())
        slow = true
        cap = 2
        assertEquals(QualityPref.LOW, chooser.quality())
    }

    @Test fun `the stream closest to the quality comes first`() {
        assertEquals("https://x/high", chooser.streams(station).first().url)
        setting = QualitySetting.MEDIUM
        assertEquals(listOf("https://x/mid", "https://x/low", "https://x/high"), chooser.streams(station).map { it.url })
    }

    @Test fun `stations are found by id`() {
        assertEquals(station, chooser.station("kroq"))
        assertNull(chooser.station("gone"))
        assertNull(chooser.station(null))
    }
}
