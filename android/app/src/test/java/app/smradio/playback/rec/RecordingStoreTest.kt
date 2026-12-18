package app.smradio.playback.rec

import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The index of recordings (filesDir/recordings.json) and the files it points to. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class RecordingStoreTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun file(name: String) = File(context.cacheDir, name).apply { writeBytes(ByteArray(10)) }

    private fun rec(id: String, f: File, title: String = "Song $id", artist: String? = "Artist", durationSec: Int = 200, partial: Boolean = false, timeMs: Long = 1) =
        Recording(id, f.toURI().toString(), f.name, title, artist, "s", "Station", listOf("pop"), timeMs, 10, durationSec, partial)

    @Test fun `what is added is there after a restart, newest first`() {
        val store = RecordingStore(context)
        store.add(rec("a", file("a.mp3")))
        store.add(rec("b", file("b.mp3")))
        assertEquals(listOf("b", "a"), RecordingStore(context).items.value.map { it.id })
    }

    @Test fun `an update changes one entry, an unknown id nothing`() {
        val store = RecordingStore(context)
        store.add(rec("a", file("a.mp3")))
        store.update("a") { it.copy(title = "New") }
        store.update("zzz") { it.copy(title = "Never") }
        assertEquals(listOf("New"), RecordingStore(context).items.value.map { it.title })
    }

    @Test fun `remove deletes the file and the entry`() {
        val f = file("a.mp3")
        val store = RecordingStore(context)
        store.add(rec("a", f))
        store.remove("a")
        assertFalse(f.exists())
        assertTrue(store.items.value.isEmpty())
    }

    @Test fun `prune forgets files deleted outside the app`() {
        val gone = file("gone.mp3")
        val store = RecordingStore(context)
        store.add(rec("kept", file("kept.mp3")))
        store.add(rec("gone", gone))
        gone.delete()
        store.prune()
        assertEquals(listOf("kept"), store.items.value.map { it.id })
    }

    @Test fun `a broken index reads as empty instead of crashing`() {
        File(context.filesDir, "recordings.json").writeText("{ not json")
        assertTrue(RecordingStore(context).items.value.isEmpty())
    }

    @Test fun `the best take of a song stays and the others go with their files`() {
        val short = file("short.mp3")
        val whole = file("whole.mp3")
        val store = RecordingStore(context)
        store.add(rec("short", short, title = "Same", durationSec = 90, partial = true))
        store.add(rec("whole", whole, title = "Same", durationSec = 210, timeMs = 2))
        val deleted = store.keepBestTake("whole")
        assertEquals(listOf("short"), deleted.map { it.id })
        assertFalse(short.exists())
        assertTrue(whole.exists())
        assertEquals(listOf("whole"), store.items.value.map { it.id })
    }

    @Test fun `a song already recorded is known by its station title`() {
        val store = RecordingStore(context)
        store.add(rec("a", file("a.mp3"), title = "Нічна", artist = "KAZKA"))
        assertTrue(store.hasSong("KAZKA - Нічна"))
        assertFalse(store.hasSong("KAZKA - Плакала"))
    }
}
