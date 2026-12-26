package app.smradio.playback.rec

import androidx.core.net.toUri
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import app.smradio.debug.DebugLog
import app.smradio.text.UiText
import app.smradio.io.writeTextAtomically
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** One saved song. Tags (station, genres) are what the "Записи" screen filters by. */
@Serializable
data class Recording(
    val id: String,
    val uri: String,
    val fileName: String,
    val title: String,
    val artist: String? = null,
    val stationId: String? = null,
    val stationName: String = "",
    val genres: List<String> = emptyList(),
    val timeMs: Long,
    val sizeBytes: Long,
    val durationSec: Int,
    /** true when the song was already running and was saved from the middle */
    val partial: Boolean = false,
    /** "song" (REC button) or "show" (scheduled recording of a whole broadcast) */
    val kind: String = "song",
    /** the system could not read the file when it was checked */
    val broken: Boolean = false,
    /** frames without their sound ([FrameChain]); null: the file has not been looked at yet */
    val lostFrames: Int? = null,
) {
    /** so much is missing that it is heard; a frame or two at a reconnect are not */
    val gappy: Boolean get() = (lostFrames ?: 0) >= 10
}

/** How [SongTakes] compares this recording with other takes of the same song. */
fun Recording.take() = SongTake(id, artist, title, durationSec, sizeBytes, partial, kind, broken, timeMs, gappy)

/** Index of recordings (filesDir/recordings.json); the audio files themselves live in Music/SantaMonicaRadio. */
/** Saved recordings as the screens see them ([RecordingStore] in the app, a fake in tests). */
interface RecordingLibrary {
    val items: StateFlow<List<Recording>>
    /** Deletes the file and the index entry. Blocking (disk). */
    fun remove(id: String)
}

class RecordingStore(private val context: Context) : RecordingLibrary {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(Recording.serializer())
    private val file = File(context.filesDir, "recordings.json")
    private val _items = MutableStateFlow(load())
    override val items: StateFlow<List<Recording>> get() = _items

    private fun load(): List<Recording> = try {
        if (file.exists()) json.decodeFromString(serializer, file.readText()).map(RecTitleRepair::once) else emptyList()
    } catch (t: Throwable) {
        Log.w(TAG, "load failed", t)
        emptyList()
    }

    @Synchronized
    private fun save(list: List<Recording>) {
        _items.value = list
        try { file.writeTextAtomically(json.encodeToString(serializer, list)) } catch (t: Throwable) { Log.w(TAG, "save failed", t) }
    }

    @Synchronized
    fun add(r: Recording) = save(listOf(r) + _items.value)

    @Synchronized
    fun update(id: String, f: (Recording) -> Recording) {
        if (_items.value.none { it.id == id }) return
        save(_items.value.map { if (it.id == id) f(it) else it })
    }

    /**
     * Checks every saved file the way a player would and logs the verdict (so the exported log says why a file does not
     * play). Raw .aac files that start with a half frame (saved by earlier versions) are repaired in place.
     * Call off the main thread.
     */
    fun audit() {
        val list = _items.value
        var bad = 0
        var fixed = 0
        for (r in list) {
            try {
                RecTitleRepair.repair(r) { t ->
                    context.getString(app.smradio.R.string.rec_title_from, java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(t)))
                }?.let { fixed ->
                    DebugLog.i("RecAudit", "название-мусор заменено: ${r.title.take(40)} → ${fixed.title}")
                    update(r.id) { it.copy(title = fixed.title, artist = fixed.artist) }
                }
                var res = RecVerify.probe(context, r.uri)
                if (!res.ok) {
                    DebugLog.w("RecAudit", "не читается: ${r.fileName} · индекс ${r.sizeBytes / 1024} КБ · ${res.describe()}")
                    val cut = RecVerify.repairHead(context, r.uri, r.fileName.substringAfterLast('.', "").lowercase())
                    if (cut > 0) {
                        res = RecVerify.probe(context, r.uri)
                        DebugLog.i("RecAudit", "починено: срезано $cut Б в начале ${r.fileName} · ${if (res.ok) "теперь читается" else "всё ещё не читается"} · ${res.describe()}")
                        if (res.ok) fixed++
                    } else if (cut < 0) {
                        DebugLog.w("RecAudit", "починить не удалось: ${r.fileName}")
                    }
                }
                if (!res.ok) bad++
                val broken = !res.ok
                if (broken != r.broken || (res.ok && (res.diskBytes != r.sizeBytes || res.durationMs / 1000 != r.durationSec.toLong()))) {
                    update(r.id) {
                        if (res.ok) it.copy(broken = false, sizeBytes = res.diskBytes, durationSec = (res.durationMs / 1000).toInt()) else it.copy(broken = true)
                    }
                }
            } catch (t: Throwable) {
                DebugLog.e("RecAudit", "сбой проверки ${r.fileName}", t)
            }
        }
        auditFrames()
        DebugLog.i("RecAudit", "проверено записей: ${list.size}, не читаются: $bad, починено: $fixed")
    }

    /**
     * A file that opens may still lack frames in the middle. For that the whole file is read, so every song is looked at
     * once and only a few at a start of the app; long broadcasts are left out.
     */
    internal fun auditFrames() {
        val turn = _items.value.filter { it.lostFrames == null && !it.broken && it.sizeBytes <= FRAMES_MAX_BYTES }.take(FRAMES_AT_ONCE)
        turn.forEach(::lookAtFrames)
        if (turn.isEmpty()) return
        val all = _items.value
        DebugLog.i("RecAudit", "кадры просмотрены у ${all.count { it.lostFrames != null }} записей из ${all.size}, с потерями: ${all.count { (it.lostFrames ?: 0) > 0 }}")
    }

    private fun lookAtFrames(r: Recording) {
        val chain = RecVerify.frames(context, r.uri, r.fileName)
        if (chain != null && !chain.whole) DebugLog.w("RecAudit", "в записи не хватает звука: ${r.fileName} · ${chain.describe()}")
        update(r.id) { it.copy(lostFrames = chain?.lost ?: 0) }
    }

    @Synchronized
    override fun remove(id: String) {
        val r = _items.value.find { it.id == id } ?: return
        deleteFile(r)
        save(_items.value.filter { it.id != id })
    }

    /**
     * The song of [id] recorded more than once (D-154): the best take stays ([SongTakes]), the others are deleted.
     * A file the system will not let the app delete (made before a reinstall) stays, with its entry. Returns what
     * was deleted. Call off the main thread.
     */
    @Synchronized
    fun keepBestTake(id: String): List<Recording> {
        // an older take may not have been looked at yet: its gaps decide what may be deleted
        val same = SongTakes.sameSong(_items.value.map { it.take() }, id).map { it.id }
        if (same.size < 2) return emptyList()
        _items.value.filter { it.id in same && it.lostFrames == null && !it.broken }.forEach(::lookAtFrames)
        val doomed = SongTakes.losers(_items.value.map { it.take() }, id).toSet()
        if (doomed.isEmpty()) return emptyList()
        val deleted = _items.value.filter { it.id in doomed && deleteFile(it) }
        if (deleted.isNotEmpty()) save(_items.value.filter { r -> deleted.none { it.id == r.id } })
        return deleted
    }

    /** Is the song of this station title already among the recordings (D-154). */
    fun hasSong(icyTitle: String): Boolean = SongTakes.inLibrary(_items.value.map { it.take() }, icyTitle)

    /** Drops entries whose file was deleted outside the app. Call off the main thread. */
    @Synchronized
    fun prune() {
        val alive = _items.value.filter { exists(it) }
        if (alive.size != _items.value.size) save(alive)
    }

    private fun exists(r: Recording): Boolean = try {
        val uri = r.uri.toUri()
        if (uri.scheme == "content") {
            context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns._ID), null, null, null)?.use { it.count > 0 } ?: false
        } else {
            File(uri.path ?: "").exists()
        }
    } catch (t: Throwable) { false }

    /** False when the file could not be deleted. */
    private fun deleteFile(r: Recording): Boolean = try {
        val uri = r.uri.toUri()
        if (uri.scheme == "content") context.contentResolver.delete(uri, null, null) > 0 else File(uri.path ?: "").delete()
    } catch (t: Throwable) {
        Log.w(TAG, "delete failed", t)
        false
    }

    private companion object {
        const val TAG = "RecordingStore"
        const val FRAMES_AT_ONCE = 10
        const val FRAMES_MAX_BYTES = 30L * 1024 * 1024
    }
}

data class RecPlayState(
    val id: String? = null,
    val playing: Boolean = false,
    val posMs: Int = 0,
    val durMs: Int = 0,
    /** why the file could not be played, shown under the title */
    val error: UiText? = null,
)
