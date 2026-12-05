package app.smradio.ai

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

    fun isSaved(song: Song): Boolean = saved.items.value.any { it.key == SavedLyrics.keyOf(song.artist, song.title) }

    suspend fun save(song: Song, language: String): Result {
        val key = SavedLyrics.keyOf(song.artist, song.title)
        val kept = saved.items.value.find { it.key == key }
        val lyrics = if (kept != null) kept.lyrics else {
            val found = try {
                repo.find(song)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                return Result(Text.FAILED, null, e.message)
            }
            if (found == null || found.instrumental || (found.lines.isEmpty() && found.plain.isNullOrBlank())) return Result(Text.NOT_FOUND, null)
            saved.save(SavedLyrics.of(song, found, now()))
            found
        }
        val text = if (kept != null) Text.ALREADY else Text.SAVED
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
