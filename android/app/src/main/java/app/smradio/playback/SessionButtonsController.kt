package app.smradio.playback

import app.smradio.text.Language
import android.content.Context
import android.os.Bundle
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import app.smradio.AppContainer
import app.smradio.R
import app.smradio.ai.LyricsQuickSave
import app.smradio.debug.DebugLog
import app.smradio.lyrics.SavedLyrics
import app.smradio.lyrics.Song
import app.smradio.lyrics.TrackName
import app.smradio.playback.SessionButtons.Button
import app.smradio.playback.rec.RecMeta
import app.smradio.ui.PrefsLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * REC and TXT beside play/pause in the media notification and on the lock screen (D-141): record the song or keep
 * its lyrics without unlocking the phone and opening the app. What the buttons are is decided by [SessionButtons];
 * this class watches the recorder, the song on the air and the saved lyrics, puts the buttons on the session and
 * runs their commands.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class SessionButtonsController(
    private val context: Context,
    private val container: AppContainer,
    /** the service's main-thread scope: the layout is set on the session from there */
    private val scope: CoroutineScope,
    private val onRecordings: () -> Unit,
    private val session: () -> MediaSession?,
) {
    /** the item playing (a station id or a recording) and the song heard now */
    private val now = MutableStateFlow<Pair<String?, Song?>>(null to null)
    /** the song whose lyrics are being looked up now, and the songs without lyrics in the base */
    private val busy = MutableStateFlow<String?>(null)
    private val missing = MutableStateFlow<Set<String>>(emptySet())

    /** the recordings are offered: there is no network */
    val offline = MutableStateFlow(false)

    private val quick get() = container.songs.lyricsQuickSave

    fun start() {
        scope.launch {
            combine(container.recording.recorder.state, container.songs.savedLyrics.items, now, busy, missing) { rec, saved, (itemId, s), b, m ->
                val radio = itemId?.let { !MediaIds.isRecording(it) } == true
                val recButton = if (radio) SessionButtons.recOf(rec.canRecord, rec.recording, rec.armed, rec.backgroundHere) else SessionButtons.Rec.NONE
                val key = s?.let { SavedLyrics.keyOf(it.artist, it.title) }
                val txt = when {
                    !radio || key == null -> SessionButtons.Txt.NONE
                    key == b -> SessionButtons.Txt.BUSY
                    SavedLyrics.own(saved, s) != null -> SessionButtons.Txt.SAVED
                    key in m -> SessionButtons.Txt.MISSING
                    else -> SessionButtons.Txt.READY
                }
                recButton to txt
            }.combine(offline) { (recButton, txt), offline -> SessionButtons.layout(recButton, txt, offline)
            // the names of the buttons change with the language
            }.combine(Language.now) { buttons, language -> buttons to language }.distinctUntilChanged().collect { (buttons, _) ->
                try {
                    session()?.setCustomLayout(buttons.map(::commandButton))
                } catch (e: Exception) {
                    DebugLog.w("Service", "кнопки уведомления не обновились: ${e.message}")
                }
            }
        }
    }

    /** The service: the item playing and the song heard now (stream metadata, already cleaned of jingles). */
    fun onSong(itemId: String?, track: String?) {
        now.value = itemId to (if (itemId == null || MediaIds.isRecording(itemId)) null else TrackName.parse(track))
    }

    /** A button of ours was pressed in the notification or on the lock screen. */
    fun handle(action: String): Boolean {
        when (action) {
            CMD_REC -> record()
            CMD_REC_CANCEL -> { DebugLog.i("UI", "уведомление: не ждать следующую песню"); container.recording.recorder.disarm() }
            CMD_LYRICS -> saveLyrics()
            CMD_RECORDINGS -> onRecordings()
            else -> return false
        }
        return true
    }

    private fun record() {
        val id = now.value.first?.takeIf { !MediaIds.isRecording(it) } ?: return
        DebugLog.i("UI", "уведомление: нажата кнопка REC")
        val st = container.network.catalog.full.stations.find { it.id == id }
        val mode = container.settings.state.value.recMode
        container.recording.recorder.toggle(RecMeta(id, st?.name, st?.genres ?: emptyList(), continuous = mode == 1, wholeOnly = mode == 2))
    }

    private fun saveLyrics() {
        val s = now.value.second ?: return
        val key = SavedLyrics.keyOf(s.artist, s.title)
        if (busy.value == key) return
        busy.value = key
        missing.value = missing.value - key
        DebugLog.i("UI", "уведомление: сохранить текст «${s.artist} — ${s.title}»")
        // the app's scope: the lookup and the AI answer finish even if the service goes away meanwhile
        container.appScope.launch {
            try {
                val language = PrefsLanguage(context).get()
                val r = withContext(Dispatchers.IO) { quick.save(s, language) }
                DebugLog.i("Lyrics", "из уведомления: ${s.artist} — ${s.title}: текст ${r.text}, смысл ${r.meaning ?: "—"}${r.error?.let { " · $it" }.orEmpty()}")
                if (r.text == LyricsQuickSave.Text.NOT_FOUND) missing.value = missing.value + key
            } finally {
                if (busy.value == key) busy.value = null
            }
        }
    }

    private fun commandButton(b: Button): CommandButton {
        val (action, icon, label) = when (b) {
            Button.REC -> Triple(CMD_REC, R.drawable.ic_session_rec, R.string.session_rec)
            Button.REC_NOW -> Triple(CMD_REC, R.drawable.ic_session_rec_now, R.string.session_rec_now)
            Button.REC_STOP -> Triple(CMD_REC, R.drawable.ic_session_stop, R.string.session_rec_stop)
            Button.REC_CANCEL -> Triple(CMD_REC_CANCEL, R.drawable.ic_session_cancel, R.string.session_rec_cancel)
            Button.TXT -> Triple(CMD_LYRICS, R.drawable.ic_session_txt, R.string.session_txt)
            Button.TXT_BUSY -> Triple(CMD_LYRICS, R.drawable.ic_session_txt_busy, R.string.session_txt_busy)
            Button.TXT_SAVED -> Triple(CMD_LYRICS, R.drawable.ic_session_txt_saved, R.string.session_txt_saved)
            Button.TXT_MISSING -> Triple(CMD_LYRICS, R.drawable.ic_session_txt_missing, R.string.session_txt_missing)
            Button.RECORDINGS -> Triple(CMD_RECORDINGS, R.drawable.ic_session_recordings, R.string.offline_play_recordings)
        }
        return CommandButton.Builder(CommandButton.ICON_UNDEFINED)
            .setCustomIconResId(icon)
            .setDisplayName(context.getString(label))
            .setSessionCommand(SessionCommand(action, Bundle.EMPTY))
            .build()
    }

    companion object {
        const val CMD_REC = "app.smradio.REC"
        const val CMD_REC_CANCEL = "app.smradio.REC_CANCEL"
        const val CMD_LYRICS = "app.smradio.SAVE_LYRICS"
        const val CMD_RECORDINGS = "app.smradio.PLAY_RECORDINGS"
        val COMMANDS = listOf(CMD_REC, CMD_REC_CANCEL, CMD_LYRICS, CMD_RECORDINGS)
    }
}
