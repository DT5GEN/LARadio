package app.smradio.lyrics

import android.content.Context
import androidx.core.content.edit
import app.smradio.debug.DebugLog
import app.smradio.playback.rec.Recording
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Follows the recordings and keeps their texts ([RecordedTexts]). The free database is not to be loaded: one song in
 * [PACE_MS], for the old recordings only while the app is on the screen. In the background it sleeps, a song just
 * recorded is asked for once.
 */
class RecLyricsKeeper(
    private val texts: RecordedTexts,
    private val recordings: StateFlow<List<Recording>>,
    private val visible: StateFlow<Boolean>,
    private val net: (visible: Boolean) -> Net,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    /** [all]: also the unreadable ones, a file may be readable again later */
    private data class Recs(val all: List<RecordedSong>, val readable: List<RecordedSong>)

    fun start() {
        scope.launch(io) {
            var before: List<RecordedSong>? = null
            var looked: Recs? = null
            val recs = recordings.map { list -> Recs(songs(list), songs(list.filter { !it.broken })) }.distinctUntilChanged()
            combine(recs, visible, ::Pair).collectLatest { (now, onScreen) ->
                // what was there and is gone; an empty list at the start is not a deletion
                val gone = before?.let { texts.onGone(it, now.all) } ?: 0
                before = now.all
                if (gone > 0) DebugLog.i("Lyrics", "запись удалена, её текст тоже: $gone")
                // a new recording gets its real length and a check against other takes first
                delay(SETTLE_MS)
                if (looked != now) {
                    val known = texts.keepKnown(now.readable)
                    looked = now
                    if (known > 0) DebugLog.i("Lyrics", "тексты записей сохранены из прочитанных раньше: $known")
                }
                while (true) {
                    val rec = texts.next(now.readable, net(onScreen))
                    if (rec == null) {
                        if (!onScreen) break
                        delay(IDLE_MS)
                        continue
                    }
                    val result = texts.keep(rec)
                    DebugLog.i("Lyrics", "текст к записи: ${rec.song.artist} — ${rec.song.title}: " + when (result) {
                        RecordedTexts.Result.SAVED -> "сохранён"
                        RecordedTexts.Result.NOT_FOUND -> "нет в базе, спрошу позже"
                        RecordedTexts.Result.FAILED -> "база не ответила, пауза"
                    })
                    delay(PACE_MS)
                }
            }
        }
    }

    companion object {
        private const val SETTLE_MS = 5_000L
        private const val PACE_MS = 20_000L
        private const val IDLE_MS = 60_000L

        /** The songs among [recs], named as the player names them ([app.smradio.ui.NowPlaying.song]); whole broadcasts and names without an artist have no text. */
        fun songs(recs: List<Recording>): List<RecordedSong> = recs.filter { it.kind == "song" }.mapNotNull { r ->
            TrackName.of(r.artist, r.title, r.durationSec.takeIf { !r.partial })?.let { RecordedSong(r.id, it, r.timeMs, r.partial) }
        }
    }
}

/** In the app's private preferences: "how many times|when". */
class PrefsTextTries(context: Context) : TextTries {
    private val prefs = context.applicationContext.getSharedPreferences("rec-lyrics-tries", Context.MODE_PRIVATE)

    override fun get(key: String): TextTry? {
        val (count, at) = prefs.getString(key, null)?.split('|')?.takeIf { it.size == 2 } ?: return null
        return TextTry(count.toIntOrNull() ?: return null, at.toLongOrNull() ?: return null)
    }

    override fun put(key: String, value: TextTry) = prefs.edit { putString(key, "${value.count}|${value.at}") }
}
