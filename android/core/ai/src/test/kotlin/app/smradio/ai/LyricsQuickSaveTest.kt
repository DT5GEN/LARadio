package app.smradio.ai

import app.smradio.lyrics.LrcLine
import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.LyricsRepository
import app.smradio.lyrics.SavedLyrics
import app.smradio.lyrics.SavedLyricsLibrary
import app.smradio.lyrics.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** TXT in the notification: the text goes to the saved lyrics and the short meaning is asked for at once. */
class LyricsQuickSaveTest {
    private val song = Song("Ja Rule", "Always On Time")
    private val text = Lyrics(listOf(LrcLine(1000, "Girl, I'm always on time"), LrcLine(4000, "Always")), null, instrumental = false)

    private class FakeRepo(var answer: Lyrics?, var error: Exception? = null) : LyricsRepository {
        var asked = 0
        override suspend fun find(song: Song): Lyrics? { asked++; error?.let { throw it }; return answer }
    }
    private class FakeSaved : SavedLyricsLibrary {
        private val list = MutableStateFlow<List<SavedLyrics>>(emptyList())
        override val items: StateFlow<List<SavedLyrics>> get() = list
        override fun save(item: SavedLyrics) { list.value = list.value.filter { it.key != item.key } + item }
        override fun remove(key: String) { list.value = list.value.filter { it.key != key } }
    }
    private class FakeExplainer(override val ready: Boolean = true, val fail: Boolean = false) : SongExplainer {
        val asked = mutableListOf<Pair<SongPrompts.Kind, String>>()
        override suspend fun explain(kind: SongPrompts.Kind, song: Song, lyrics: String?, language: String): SongNote {
            asked += kind to language
            if (fail) throw IllegalStateException("busy")
            return SongNote("смысл", service = "Z.ai", model = "glm")
        }
    }
    private class FakeNotes : SongNotesStore {
        val map = mutableMapOf<String, SongNote>()
        override fun get(key: String) = map[key]
        override fun put(key: String, note: SongNote) { map[key] = note }
    }

    @Test fun `found lyrics are saved and the short meaning is asked in the chosen language`() = runBlocking {
        val saved = FakeSaved(); val notes = FakeNotes(); val ai = FakeExplainer()
        val r = LyricsQuickSave(FakeRepo(text), saved, ai, notes) { 42L }.save(song, "ru")
        assertEquals(LyricsQuickSave.Text.SAVED, r.text)
        assertEquals(LyricsQuickSave.Meaning.READY, r.meaning)
        assertEquals(SavedLyrics.keyOf("Ja Rule", "Always On Time"), saved.items.value.single().key)
        assertEquals(42L, saved.items.value.single().savedAt)
        assertEquals(listOf(SongPrompts.Kind.GIST to "ru"), ai.asked)
        // the same key the lyrics page looks up, so its button glows at once
        assertNotNull(notes.get(SongNoteKey.of(SongPrompts.Kind.GIST, song, "ru")))
    }

    @Test fun `no lyrics in the base — nothing saved, no AI request`() = runBlocking {
        val saved = FakeSaved(); val ai = FakeExplainer()
        val r = LyricsQuickSave(FakeRepo(null), saved, ai, FakeNotes()) { 0L }.save(song, "ru")
        assertEquals(LyricsQuickSave.Text.NOT_FOUND, r.text)
        assertTrue(saved.items.value.isEmpty())
        assertTrue(ai.asked.isEmpty())
    }

    @Test fun `an instrumental counts as no lyrics`() = runBlocking {
        val r = LyricsQuickSave(FakeRepo(Lyrics(emptyList(), null, instrumental = true)), FakeSaved(), FakeExplainer(), FakeNotes()) { 0L }.save(song, "ru")
        assertEquals(LyricsQuickSave.Text.NOT_FOUND, r.text)
    }

    @Test fun `a network error is told apart from a missing text`() = runBlocking {
        val r = LyricsQuickSave(FakeRepo(null, java.io.IOException("no host")), FakeSaved(), FakeExplainer(), FakeNotes()) { 0L }.save(song, "ru")
        assertEquals(LyricsQuickSave.Text.FAILED, r.text)
        assertNull(r.meaning)
    }

    @Test fun `already saved with a kept meaning — no second lookup and no second request`() = runBlocking {
        val saved = FakeSaved(); val notes = FakeNotes(); val ai = FakeExplainer(); val repo = FakeRepo(text)
        val quick = LyricsQuickSave(repo, saved, ai, notes) { 0L }
        quick.save(song, "ru")
        val again = quick.save(song, "ru")
        assertEquals(LyricsQuickSave.Text.ALREADY, again.text)
        assertEquals(LyricsQuickSave.Meaning.KEPT, again.meaning)
        assertEquals(1, repo.asked)
        assertEquals(1, ai.asked.size)
    }

    @Test fun `no AI service — the text is still saved`() = runBlocking {
        val saved = FakeSaved()
        val r = LyricsQuickSave(FakeRepo(text), saved, FakeExplainer(ready = false), FakeNotes()) { 0L }.save(song, "ru")
        assertEquals(LyricsQuickSave.Text.SAVED, r.text)
        assertEquals(LyricsQuickSave.Meaning.NO_SERVICE, r.meaning)
        assertEquals(1, saved.items.value.size)
    }

    @Test fun `the AI fails — the text stays saved, the meaning is marked failed`() = runBlocking {
        val saved = FakeSaved()
        val r = LyricsQuickSave(FakeRepo(text), saved, FakeExplainer(fail = true), FakeNotes()) { 0L }.save(song, "ru")
        assertEquals(LyricsQuickSave.Text.SAVED, r.text)
        assertEquals(LyricsQuickSave.Meaning.FAILED, r.meaning)
        assertEquals(1, saved.items.value.size)
    }

    // user 06.12: a song recorded again is liked — its text is kept by itself, without asking the AI
    @Test fun `saving only the text asks no AI`() = runBlocking {
        val saved = FakeSaved(); val ai = FakeExplainer()
        val quick = LyricsQuickSave(FakeRepo(text), saved, ai, FakeNotes())
        assertEquals(LyricsQuickSave.Text.SAVED, quick.saveText(song))
        assertEquals(LyricsQuickSave.Text.ALREADY, quick.saveText(song))
        assertEquals(1, saved.items.value.size)
        assertTrue(ai.asked.isEmpty())
    }

    @Test fun `a text kept for a recording becomes the listener's own, word for word`() = runBlocking {
        val saved = FakeSaved(); val repo = FakeRepo(null)
        saved.save(SavedLyrics.of(song.copy(durationSec = 200), text, 1).copy(auto = true))
        val quick = LyricsQuickSave(repo, saved, FakeExplainer(), FakeNotes()) { 9L }
        assertFalse(quick.isSaved(song))
        assertEquals(LyricsQuickSave.Text.SAVED, quick.saveText(song))
        val own = saved.items.value.single()
        assertEquals(listOf(false, 9L, 200, text.lines), listOf(own.auto, own.savedAt, own.durationSec, own.lyrics.lines))
        assertEquals(0, repo.asked)
    }

    @Test fun `no text in the base means nothing to keep`() = runBlocking {
        val saved = FakeSaved()
        assertEquals(LyricsQuickSave.Text.NOT_FOUND, LyricsQuickSave(FakeRepo(null), saved, FakeExplainer(), FakeNotes()).saveText(song))
        assertTrue(saved.items.value.isEmpty())
    }

    @Test fun `the heart on the lyrics page shows a song already kept`() = runBlocking {
        val quick = LyricsQuickSave(FakeRepo(text), FakeSaved(), FakeExplainer(), FakeNotes())
        assertFalse(quick.isSaved(song))
        quick.saveText(song)
        assertTrue(quick.isSaved(Song("ja rule", "always on time ")))
    }

    @Test fun `plain text without timing is kept and explained too`() = runBlocking {
        val saved = FakeSaved()
        val r = LyricsQuickSave(FakeRepo(Lyrics(emptyList(), "Girl, I'm always on time", false)), saved, FakeExplainer(), FakeNotes()).save(song, "ru")
        assertEquals(LyricsQuickSave.Result(LyricsQuickSave.Text.SAVED, LyricsQuickSave.Meaning.READY), r)
        assertEquals("Girl, I'm always on time", saved.items.value.single().plain)
    }

    @Test fun `an answer with neither lines nor text is not kept`() = runBlocking {
        assertEquals(LyricsQuickSave.Text.NOT_FOUND, LyricsQuickSave(FakeRepo(Lyrics(emptyList(), " ", false)), FakeSaved(), FakeExplainer(), FakeNotes()).saveText(song))
    }
}
