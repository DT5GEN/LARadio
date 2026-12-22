package app.smradio.ui

import app.smradio.lyrics.RecOffsets
import org.junit.Assert.assertEquals
import org.junit.Test

/** The offset between a saved recording and its lyrics: set once per recording and kept. */
class ListenViewModelTest {
    private class FakeOffsets(val saved: MutableMap<String, Long> = mutableMapOf()) : RecOffsets {
        override fun all(): Map<String, Long> = saved.toMap()
        override fun save(recordingId: String, offsetMs: Long) { saved[recordingId] = offsetMs }
        override fun remove(recordingIds: Set<String>) { saved -= recordingIds }
    }

    private val store = FakeOffsets(mutableMapOf("old" to 3_000L))
    private val vm = ListenViewModel(store)

    @Test fun `offsets saved earlier are there from the start`() = assertEquals(3_000L, vm.offsets.value["old"])

    @Test fun `a shift found for another text is forgotten, those of other recordings stay`() {
        vm.set("a", 500)
        vm.forget(setOf("a", "unknown"))
        assertEquals(mapOf("old" to 3_000L), vm.offsets.value)
        assertEquals(mapOf("old" to 3_000L), store.saved.toMap())
    }

    @Test fun `the buttons move the offset of one recording and it is saved`() {
        vm.shift("a", 500)
        vm.shift("a", 5_000)
        assertEquals(5_500L, vm.offsets.value["a"])
        assertEquals(5_500L, store.saved["a"])
        assertEquals(3_000L, vm.offsets.value["old"])
    }

    @Test fun `a hold on the sung line sets the offset exactly, within ten minutes`() {
        vm.set("a", 7_250)
        assertEquals(7_250L, vm.offsets.value["a"])
        // a recording may begin near the end of the song
        vm.set("a", 200_000)
        assertEquals(200_000L, vm.offsets.value["a"])
        vm.set("a", 900_000)
        assertEquals(600_000L, vm.offsets.value["a"])
    }
}
