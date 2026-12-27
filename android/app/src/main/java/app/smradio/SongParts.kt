package app.smradio

import android.content.Context
import app.smradio.ai.AiAsk
import app.smradio.ai.AiConfigStore
import app.smradio.ai.AiSongExplainer
import app.smradio.ai.AiTranslator
import app.smradio.ai.FileAiConfigStore
import app.smradio.ai.FileSongNotes
import app.smradio.ai.HttpAiAsk
import app.smradio.ai.LyricsQuickSave
import app.smradio.ai.SongExplainer
import app.smradio.ai.SongNotesStore
import app.smradio.debug.DebugLog
import app.smradio.lyrics.FileSavedLyricsLibrary
import app.smradio.lyrics.LrclibLyrics
import app.smradio.lyrics.LyricsRepository
import app.smradio.lyrics.LyricsSearch
import app.smradio.lyrics.MlKitTranslator
import app.smradio.lyrics.PrefsTextTries
import app.smradio.lyrics.RecordedTexts
import app.smradio.lyrics.SavedFirstLyrics
import app.smradio.lyrics.SavedLyricsLibrary
import app.smradio.lyrics.TrackName
import app.smradio.lyrics.Translator
import app.smradio.lyrics.songLengthMs
import java.io.File
import java.util.concurrent.TimeUnit

/** Everything about the words of a song: the texts, the translation, the AI services. */
class SongParts(context: Context, network: NetworkParts) {
    // not the cache folder: on a full phone the system empties it, and the texts are gone when there is no network (D-174)
    private val lrclib = LrclibLyrics(
        network.http,
        File(context.noBackupFilesDir, "lyrics").also { dir ->
            if (!dir.exists()) File(context.cacheDir, "lyrics").renameTo(dir)
        },
    )
    val lyricsSearch: LyricsSearch = lrclib
    val translator: Translator by lazy { MlKitTranslator() }
    /** starred lyrics: in files, not cache (the system may clear the cache) */
    val savedLyrics: SavedLyricsLibrary = FileSavedLyricsLibrary(File(context.filesDir, SAVED_LYRICS), { DebugLog.i("Lyrics", it) })
    /** the text of the song that plays: the saved one first, then the database */
    val lyrics: LyricsRepository = SavedFirstLyrics(savedLyrics, lrclib)

    /** the texts of recorded songs, kept by themselves ([RecLyricsKeeper]); the database is asked past the saved ones */
    val recordedTexts by lazy { RecordedTexts(savedLyrics, lrclib, PrefsTextTries(context)) }

    /** AI services for "the meaning of the song" and "the detailed analysis" (hidden screen; keys only on the phone) */
    val aiConfig: AiConfigStore = FileAiConfigStore(File(context.filesDir, "ai.json"))
    /** answers take tens of seconds and must not go through the station proxy fallback with its short timeouts */
    val aiAsk: AiAsk by lazy {
        val direct = network.http.newBuilder().apply { interceptors().clear() }
            .readTimeout(150, TimeUnit.SECONDS).callTimeout(180, TimeUnit.SECONDS).build()
        HttpAiAsk(
            client = { way ->
                if (way < 0) direct
                // a service that refuses the country is asked again through the user's VPN profiles
                else network.proxy.clientThrough(way).newBuilder().readTimeout(150, TimeUnit.SECONDS).callTimeout(180, TimeUnit.SECONDS).build()
            },
            vpnCount = { network.proxy.profileCount },
        )
    }
    /** lyrics translated by meaning by the same services (the choice "✦ ИИ" on the lyrics page) */
    val aiTranslator: Translator by lazy { AiTranslator({ aiConfig.config.value.profiles }, aiAsk) }
    val songExplainer: SongExplainer by lazy { AiSongExplainer({ aiConfig.config.value.profiles }, aiAsk) }
    /** TXT in the notification and a song recorded again: the text to the saved lyrics (D-141, D-154) */
    val lyricsQuickSave by lazy { LyricsQuickSave(lyrics, savedLyrics, songExplainer, songNotes) }
    val songNotes: SongNotesStore by lazy { FileSongNotes(File(context.filesDir, "song-notes.json")) }

    /** How long the song called [title] is by the lyrics database; null when it does not know. */
    suspend fun lengthMs(title: String): Long? = try {
        TrackName.parse(title)?.let { lrclib.find(it) }?.songLengthMs()
    } catch (_: Throwable) {
        null
    }

    /** A song recorded again is liked: its text goes to the saved lyrics, no AI request (D-154). */
    suspend fun saveLiked(title: String) {
        val song = TrackName.parse(title) ?: return
        val result = try { lyricsQuickSave.saveText(song) } catch (_: Throwable) { null }
        DebugLog.i("Lyrics", "текст песни, записанной снова: ${result ?: "ошибка"} · ${song.artist} — ${song.title}")
    }

    companion object {
        const val SAVED_LYRICS = "saved-lyrics.json"
    }
}
