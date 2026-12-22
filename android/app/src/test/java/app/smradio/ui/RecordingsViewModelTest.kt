package app.smradio.ui

import app.smradio.playback.rec.Recording
import app.smradio.playback.rec.RecordingLibrary
import app.smradio.schedule.PlanStore
import app.smradio.schedule.RecPlan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Recordings list and the recording schedule, with in-memory stores instead of files and system alarms. */
@OptIn(ExperimentalCoroutinesApi::class)
class RecordingsViewModelTest {
    private class FakeLibrary : RecordingLibrary {
        override val items = MutableStateFlow(listOf(rec("r1"), rec("r2")))
        override fun remove(id: String) { items.value = items.value.filterNot { it.id == id } }
    }

    private class FakePlans : PlanStore {
        override val items = MutableStateFlow<List<RecPlan>>(emptyList())
        override fun add(plan: RecPlan) { items.value = items.value + plan }
        override fun remove(id: String) { items.value = items.value.filterNot { it.id == id } }
        override fun setEnabled(id: String, enabled: Boolean) {
            items.value = items.value.map { if (it.id == id) it.copy(enabled = enabled) else it }
        }
        override fun update(plan: RecPlan) { items.value = items.value.map { if (it.id == plan.id) plan else it } }
    }

    companion object {
        fun rec(id: String) = Recording(id = id, uri = "content://$id", fileName = "$id.mp3", title = id, timeMs = 0, sizeBytes = 0, durationSec = 0)
        fun plan(id: String) = RecPlan(id = id, stationId = "krrl", stationName = "REAL 92.3", startMs = 0, durationMin = 60)
    }

    private val dispatcher = UnconfinedTestDispatcher()
    private val library = FakeLibrary()
    private val plans = FakePlans()
    private lateinit var vm: RecordingsViewModel

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        vm = RecordingsViewModel(library, plans, io = dispatcher)
    }

    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `deleting a recording removes it from the list`() {
        vm.delete(rec("r1"))
        assertEquals(listOf("r2"), vm.recordings.value.map { it.id })
    }

    @Test fun `the search is kept while the screen is open and ends when it is left`() {
        assertEquals(null, vm.search.value)
        vm.setSearch("kazka")
        assertEquals("kazka", vm.search.value)
        vm.setSearch(null)
        assertEquals(null, vm.search.value)
    }

    @Test fun `the words of a recorded song are there for the search`() = kotlinx.coroutines.runBlocking {
        library.items.value = listOf(rec("r1").copy(artist = "KAZKA", title = "Нічна"), rec("r2"))
        val text = app.smradio.lyrics.Lyrics(emptyList(), "Дорога кличЁ", false)
        val saved = MutableStateFlow(listOf(app.smradio.lyrics.SavedLyrics.of(app.smradio.lyrics.Song("kazka", "нічна"), text, 1)))
        vm = RecordingsViewModel(library, plans, io = dispatcher, lyrics = saved, work = dispatcher)
        assertEquals(mapOf("r1" to "дорога кличе"), vm.words.first { it.isNotEmpty() })
    }

    @Test fun `a plan can be added, switched off and on, and deleted`() {
        vm.addPlan(plan("p1"))
        vm.togglePlan(vm.plans.value.single())
        assertEquals(false, vm.plans.value.single().enabled)
        vm.togglePlan(vm.plans.value.single())
        assertEquals(true, vm.plans.value.single().enabled)
        vm.deletePlan(vm.plans.value.single())
        assertTrue(vm.plans.value.isEmpty())
    }

    @Test fun `a plan can be edited — the same plan with a new time, length and repeat`() {
        vm.addPlan(plan("p1"))
        vm.updatePlan(plan("p1").copy(startMs = 5_000, durationMin = 90, repeat = app.smradio.schedule.Repeat.DAILY))
        val p = vm.plans.value.single()
        assertEquals(5_000L, p.startMs)
        assertEquals(90, p.durationMin)
        assertEquals(app.smradio.schedule.Repeat.DAILY, p.repeat)
    }
}
