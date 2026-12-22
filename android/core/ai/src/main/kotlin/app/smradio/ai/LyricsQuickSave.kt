package app.smradio.ai

import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.LyricsRepository
import app.smradio.lyrics.SavedLyrics
import app.smradio.lyrics.SavedLyricsLibrary
import app.smradio.lyrics.Song

/** The key of a kept answer: the lyrics page and the notification button look up the same one. */
object SongNoteKey {
    fun of(kind: SongPrompts.Kind, song: Song, language: String) = "${SavedLyrics.keyOf(song.artist, song.title)}|${kind.id}|$language"
}

/**
 * TXT in the notification (D-141): the listener likes a song but the phone is locked, so he cannot read the text
 * now. The lyrics go to the saved ones and the short meaning is asked for at once, so it is waiting when he opens
 * the song later. The text is saved even when no AI service is connected or it fails.
 */
class LyricsQuickSave(
    private val repo: LyricsRepository,
    private val saved: SavedLyricsLibrary,
    private val explainer: SongExplainer,
    private val notes: SongNotesStore,
    private val now: () -> Long = System::currentTimeMillis,
) {
    enum class Text { SAVED, ALREADY, NOT_FOUND, FAILED }
    enum class Meaning { READY, KEPT, NO_SERVICE, FAILED }

    /** [meaning] null: not asked (no text). [error] is for the log. */
    data class Result(val text: Text, val meaning: Meaning?, val error: String? = null)

    fun isSaved(song: Song): Boolean = SavedLyrics.own(saved.items.value, song) != null

    /** Only the text, no AI (D-154: a song recorded again is liked, its text is kept by itself). */
    suspend fun saveText(song: Song): Text = keepText(song).text

    private class Kept(val text: Text, val lyrics: Lyrics?, val error: String? = null)

    /** The lyrics into the saved ones, unless they are there already. */
    private suspend fun keepText(song: Song): Kept {
        SavedLyrics.find(saved.items.value, song)?.let {
            if (!it.auto) return Kept(Text.ALREADY, it.lyrics)
            // the text of a recording becomes own as it is: the recording is timed by it
            saved.save(it.copy(auto = false, savedAt = now()))
            return Kept(Text.SAVED, it.lyrics)
        }
        val found = try {
            repo.find(song)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            return Kept(Text.FAILED, null, e.message)
        }
        if (found == null || found.instrumental || (found.lines.isEmpty() && found.plain.isNullOrBlank())) return Kept(Text.NOT_FOUND, null)
        saved.save(SavedLyrics.of(song, found, now()))
        return Kept(Text.SAVED, found)
    }

    suspend fun save(song: Song, language: String): Result {
        val kept = keepText(song)
        val lyrics = kept.lyrics ?: return Result(kept.text, null, kept.error)
        val text = kept.text
        val noteKey = SongNoteKey.of(SongPrompts.Kind.GIST, song, language)
        if (notes.get(noteKey) != null) return Result(text, Meaning.KEPT)
        if (!explainer.ready) return Result(text, Meaning.NO_SERVICE)
        val body = lyrics.lines.joinToString("\n") { it.text }.ifBlank { lyrics.plain.orEmpty() }
        return try {
            notes.put(noteKey, explainer.explain(SongPrompts.Kind.GIST, song, body, language))
            Result(text, Meaning.READY)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result(text, Meaning.FAILED, e.message)
        }
    }
}
