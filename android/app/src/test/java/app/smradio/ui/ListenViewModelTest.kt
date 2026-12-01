package app.smradio.ui

import app.smradio.lyrics.RecOffsets
import org.junit.Assert.assertEquals
import org.junit.Test

/** The offset between a saved recording and its lyrics: set once per recording and kept. */
class ListenViewModelTest {
    private class FakeOffsets(val saved: MutableMap<String, Long> = mutableMapOf()) : RecOffsets {
        override fun all(): Map<String, Long> = saved.toMap()
        override fun save(recordingId: String, offsetMs: Long) { saved[recordingId] = offsetMs }
    }

    private val store = FakeOffsets(mutableMapOf("old" to 3_000L))
    private val vm = ListenViewModel(store)

    @Test fun `offsets saved earlier are there from the start`() = assertEquals(3_000L, vm.offsets.value["old"])

    @Test fun `the buttons move the offset of one recording and it is saved`() {
        vm.shift("a", 500)
        vm.shift("a", 5_000)
        assertEquals(5_500L, vm.offsets.value["a"])
        assertEquals(5_500L, store.saved["a"])
        assertEquals(3_000L, vm.offsets.value["old"])
    }

    @Test fun `a hold on the sung line sets the offset exactly, within two minutes`() {
        vm.set("a", 7_250)
        assertEquals(7_250L, vm.offsets.value["a"])
        vm.set("a", 500_000)
        assertEquals(120_000L, vm.offsets.value["a"])
    }
}
