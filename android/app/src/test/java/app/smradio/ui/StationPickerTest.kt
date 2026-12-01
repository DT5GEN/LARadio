package app.smradio.ui

import app.smradio.data.Genre
import app.smradio.data.Station
import app.smradio.data.Stream
import app.smradio.ui.StationPicker.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StationPickerTest {
    private val s = listOf(Stream("http://x"))
    private val genres = listOf(Genre("rock", "Rock", "Рок", order = 2), Genre("hiphop", "Hip-Hop", "Хип-хоп", order = 1))
    private val power = Station("power", "POWER 106", "la", callsign = "KPWR", frequency = "105.9 FM", genres = listOf("hiphop"), streams = s)
    private val real = Station("real", "REAL 92.3", "la", frequency = "92.3 FM", genres = listOf("hiphop", "rock"), streams = s)
    private val kroq = Station("kroq", "KROQ", "la", city = "Pasadena", genres = listOf("rock"), streams = s)
    private val talk = Station("talk", "KFI AM 640", "la", genres = listOf("news"), streams = s)
    private val dead = Station("dead", "Dead FM", "la", genres = listOf("rock"))
    private val rne = Station("rne", "Radio 3", "es", genres = listOf("rock"), streams = s)
    private val all = listOf(power, real, kroq, talk, dead, rne)

    private fun ids(sec: StationPicker.Section) = sec.stations.map { it.id }

    @Test fun groupsOneCountryByGenreOrder() {
        val r = StationPicker.sections(all, genres, "la", "", emptySet())
        assertEquals(listOf(Kind.GENRE, Kind.GENRE, Kind.OTHER), r.map { it.kind })
        assertEquals(listOf("hiphop", "rock", null), r.map { it.genreId })
        assertEquals(listOf("power", "real"), ids(r[0]))
        assertEquals(listOf("kroq"), ids(r[1]))
        assertEquals(listOf("talk"), ids(r[2]))
    }

    @Test fun stationAppearsOnlyUnderItsFirstKnownGenre() {
        val r = StationPicker.sections(all, genres, "la", "", emptySet())
        assertEquals(1, r.sumOf { sec -> sec.stations.count { it.id == "real" } })
    }

    @Test fun otherCountriesAndUnplayableAreHidden() {
        val r = StationPicker.sections(all, genres, "la", "", emptySet())
        val shown = r.flatMap { ids(it) }
        assertTrue("rne" !in shown && "dead" !in shown)
    }

    @Test fun allCountriesShowsEveryCountry() {
        val r = StationPicker.sections(all, genres, StationPicker.ALL, "", emptySet())
        assertTrue("rne" in r.flatMap { ids(it) })
    }

    @Test fun favoritesComeFirst() {
        val r = StationPicker.sections(all, genres, "la", "", setOf("kroq", "rne"))
        assertEquals(Kind.FAVORITES, r[0].kind)
        assertEquals(listOf("kroq"), ids(r[0]))
    }

    @Test fun searchIsFlatAndMatchesNameCallsignFrequencyCity() {
        assertEquals(listOf("power"), ids(StationPicker.sections(all, genres, "la", "kpwr", emptySet()).single()))
        assertEquals(listOf("real"), ids(StationPicker.sections(all, genres, "la", "92.3", emptySet()).single()))
        assertEquals(listOf("kroq"), ids(StationPicker.sections(all, genres, "la", " pasa ", emptySet()).single()))
        val r = StationPicker.sections(all, genres, "la", "power", emptySet())
        assertEquals(Kind.RESULTS, r.single().kind)
    }

    @Test fun searchWithAllCountriesLooksEverywhere() {
        assertEquals(listOf("rne"), ids(StationPicker.sections(all, genres, StationPicker.ALL, "radio 3", emptySet()).single()))
    }

    @Test fun noMatchGivesEmptyList() {
        assertTrue(StationPicker.sections(all, genres, "la", "zzz", emptySet()).isEmpty())
    }

    @Test fun startRegionIsTheStationPlayingIfItIsATab() {
        assertEquals("es", StationPicker.startRegion(listOf("la", "es"), playingRegion = "es"))
        assertEquals("la", StationPicker.startRegion(listOf("la", "es"), playingRegion = "se"))
        assertEquals("la", StationPicker.startRegion(listOf("la", "es"), playingRegion = null))
        assertEquals(StationPicker.ALL, StationPicker.startRegion(emptyList(), playingRegion = null))
    }
}
