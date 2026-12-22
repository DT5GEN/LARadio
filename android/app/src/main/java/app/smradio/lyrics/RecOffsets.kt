package app.smradio.lyrics

import androidx.core.content.edit
import android.content.Context

/**
 * The offset between a saved recording and its lyrics (lyrics time = recording position + offset). A recording
 * never changes, so the offset found once stays right for it, until the listener chooses a text with other times.
 */
interface RecOffsets {
    fun all(): Map<String, Long>
    fun save(recordingId: String, offsetMs: Long)
    fun remove(recordingIds: Set<String>)
}

/** In the app's private preferences, one entry per recording id. */
class PrefsRecOffsets(context: Context) : RecOffsets {
    private val prefs = context.applicationContext.getSharedPreferences("rec-lyrics-offset", Context.MODE_PRIVATE)

    override fun all(): Map<String, Long> = prefs.all.mapNotNull { (k, v) -> (v as? Long)?.let { k to it } }.toMap()

    override fun save(recordingId: String, offsetMs: Long) {
        prefs.edit { putLong(recordingId, offsetMs) }
    }

    override fun remove(recordingIds: Set<String>) = prefs.edit { recordingIds.forEach { remove(it) } }
}
