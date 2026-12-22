package app.smradio.lyrics

import app.smradio.playback.rec.Recording
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** When the texts of recordings are asked for: soon after a recording, slowly for the old ones, nothing in the background. */
@OptIn(ExperimentalCoroutinesApi::class)
class RecLyricsKeeperTest {
    private val library = object : SavedLyricsLibrary {
        override val items = MutableStateFlow<List<SavedLyrics>>(emptyList())
        override fun save(item: SavedLyrics) { items.value = items.value.filter { it.key != item.key } + item }
        override fun remove(key: String) { items.value = items.value.filter { it.key != key } }
    }
    private val asked = mutableListOf<String>()
    private val base = object : LyricsRepository {
        override suspend fun find(song: Song): Lyrics { asked += song.title; return Lyrics(emptyList(), "text of ${song.title}", false) }
    }
    private val tries = object : TextTries {
        override fun get(key: String): TextTry? = null
        override fun put(key: String, value: TextTry) = Unit
    }
    private val recs = MutableStateFlow<List<Recording>>(emptyList())
    private val visible = MutableStateFlow(true)

    private fun rec(title: String, at: Long = 0, kind: String = "song", broken: Boolean = false, artist: String? = "KAZKA") =
        Recording("r$title", "file:///$title", "$title.mp3", title, artist, timeMs = at, sizeBytes = 1, durationSec = 200, kind = kind, broken = broken)

    private fun run(block: suspend kotlinx.coroutines.test.TestScope.() -> Unit) = runTest {
        val texts = RecordedTexts(library, base, tries) { NOW }
        RecLyricsKeeper(texts, recs, visible, { v -> Net(online = true, unmetered = true, visible = v) }, backgroundScope, StandardTestDispatcher(testScheduler)).start()
        block()
    }

    @Test fun `old recordings are asked one at a time, only on the screen`() = run {
        recs.value = (1..5).map { rec("$it") }
        advanceTimeBy(30_000)
        assertEquals("two in half a minute", 2, asked.size)
        visible.value = false
        advanceTimeBy(600_000)
        assertEquals(2, asked.size)
        visible.value = true
        advanceTimeBy(600_000)
        assertEquals(5, asked.size)
        assertTrue(library.items.value.all { it.auto })
    }

    @Test fun `a song just recorded gets its text in the background too`() = run {
        visible.value = false
        recs.value = listOf(rec("old"))
        advanceTimeBy(60_000)
        recs.value = listOf(rec("new", at = NOW), rec("old"))
        advanceTimeBy(60_000)
        assertEquals(listOf("new"), asked)
    }

    @Test fun `the text is asked for the way the player asks when the recording plays`() {
        val whole = rec("a")
        val part = rec("b").copy(partial = true)
        for (r in listOf(whole, part)) assertEquals(app.smradio.ui.NowPlaying.song(r) { null to null }, RecLyricsKeeper.songs(listOf(r)).single().song)
    }

    @Test fun `a deleted recording takes its text along`() = run {
        recs.value = listOf(rec("a"), rec("b"))
        advanceTimeBy(60_000)
        recs.value = listOf(rec("b"))
        advanceTimeBy(1_000)
        assertEquals(listOf("b"), library.items.value.map { it.title })
    }

    @Test fun `the list appearing empty at the start deletes nothing`() = run {
        library.save(SavedLyrics.of(Song("KAZKA", "a", 200), Lyrics(emptyList(), "x", false), 1).copy(auto = true))
        advanceTimeBy(60_000)
        assertEquals(1, library.items.value.size)
    }

    @Test fun `broadcasts, unreadable files and names without an artist are left out`() = run {
        recs.value = listOf(rec("a", kind = "show"), rec("b", broken = true), rec("Запись с 21_05", artist = null))
        advanceTimeBy(600_000)
        assertTrue(asked.isEmpty())
    }

    private companion object { const val NOW = 1_000L * 24 * 3_600_000 }
}
