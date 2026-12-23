package app.smradio.ui

import app.smradio.data.BufferProfile
import app.smradio.data.QualitySetting
import app.smradio.data.Settings
import app.smradio.data.SettingsRepository
import app.smradio.data.SleepControl
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The settings screen logic, tested with in-memory fakes instead of DataStore and the real timer. */
class SettingsViewModelTest {
    private class FakeSettings : SettingsRepository {
        override val settings = MutableStateFlow(Settings())
        var saves = 0
        override fun update(block: (Settings) -> Settings) { settings.value = block(settings.value); saves++ }
    }

    private class FakeSleep : SleepControl {
        val end = MutableStateFlow<Long?>(null)
        override val endAtMs: StateFlow<Long?> = end
        var startedMinutes = 0
        override fun start(minutes: Int) { startedMinutes = minutes; end.value = minutes * 60_000L }
        override fun cancel() { end.value = null }
    }

    private val settings = FakeSettings()
    private val sleep = FakeSleep()
    private val vm = SettingsViewModel(settings, sleep)

    @Test fun `quality, buffer, CRT level and REC mode go to the repository`() {
        vm.setQuality(QualitySetting.LOW)
        vm.setBuffer(BufferProfile.ROAD)
        vm.setCrt(3)
        vm.setRecMode(1)
        val s = settings.settings.value
        assertEquals(QualitySetting.LOW, s.quality)
        assertEquals(BufferProfile.ROAD, s.buffer)
        assertEquals(3, s.crt)
        assertEquals(1, s.recMode)
        assertEquals(4, settings.saves)
    }

    @Test fun `the lyrics in landscape are big until the listener chooses otherwise`() {
        assertEquals(true, vm.settings.value.bigLyrics)
        vm.setBigLyrics(false)
        assertEquals(false, settings.settings.value.bigLyrics)
    }

    @Test fun `the CRT disturbances and the way to the countries are as before until chosen`() {
        assertEquals(listOf(null, null, true), vm.settings.value.let { listOf(it.crtBand, it.crtJumps, it.countriesButton) })
        vm.setCrtBand(false)
        vm.setCrtJumps(true)
        vm.setCountriesButton(false)
        assertEquals(listOf(false, true, false), settings.settings.value.let { listOf(it.crtBand, it.crtJumps, it.countriesButton) })
    }

    @Test fun `changing one setting keeps the others`() {
        vm.setBuffer(BufferProfile.ROAD)
        vm.setDebug(true)
        assertEquals(BufferProfile.ROAD, settings.settings.value.buffer)
        assertEquals(true, settings.settings.value.debug)
    }

    @Test fun `the screen sees what the repository holds`() {
        settings.update { it.copy(crt = 0) }
        assertEquals(0, vm.settings.value.crt)
    }

    @Test fun `sleep timer starts with the chosen minutes and zero turns it off`() {
        vm.setSleepTimer(30)
        assertEquals(30, sleep.startedMinutes)
        vm.setSleepTimer(0)
        assertNull(vm.sleepEnd.value)
    }
}
