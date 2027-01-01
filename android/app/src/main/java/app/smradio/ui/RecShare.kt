package app.smradio.ui

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import app.smradio.R
import app.smradio.debug.DebugLog
import app.smradio.playback.rec.Recording
import app.smradio.share.AacToM4a
import app.smradio.share.Sending
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Sends saved songs whole, to any app ([Sending]). Raw .aac songs are first repacked into .m4a ([AacToM4a]): messengers
 * play those, a bare .aac they show as a document.
 */
object RecShare {
    /** repacking is light, but one share stays bounded */
    const val MAX_FILES = 30

    /** Returns an error text or null. Repacks on a background thread; opens the window of the phone on the main one. */
    suspend fun share(context: Context, recs: List<Recording>): String? {
        if (recs.size > MAX_FILES) return context.getString(R.string.share_too_many, MAX_FILES)
        val dir = File(context.cacheDir, "share")
        val files = withContext(Dispatchers.IO) {
            AacToM4a.cleanup(dir)
            recs.mapNotNull { rec -> fileOf(context, rec, dir) }
        }
        if (files.isEmpty()) return context.getString(R.string.share_unsupported)
        return Sending.open(context, files.map { it.second }, Sending.typeOf(files.map { it.first }))
    }

    /** The file to send and its name: an .aac repacked into .m4a, anything else as it is; null if it cannot be shared. */
    private fun fileOf(context: Context, rec: Recording, dir: File): Pair<String, Uri>? {
        val original = rec.uri.toUri().takeIf { it.scheme == "content" } ?: return null
        if (!AacToM4a.needed(rec)) return rec.fileName to original
        return try {
            val t0 = System.currentTimeMillis()
            val f = AacToM4a.convert(context, rec, dir)
            DebugLog.i("Share", "«${rec.title}»: .aac → .m4a за ${System.currentTimeMillis() - t0} мс, ${f.length() / 1024} КБ")
            f.name to FileProvider.getUriForFile(context, context.packageName + ".logs", f)
        } catch (t: Throwable) {
            DebugLog.w("Share", "«${rec.title}»: переупаковать в .m4a не удалось (${t.message}), отправляю .aac")
            rec.fileName to original
        }
    }

    /** The kind of the file the other app gets, "MP3"; null: its name does not say. */
    fun formatOf(rec: Recording): String? = if (AacToM4a.needed(rec)) "M4A" else rec.fileName.substringAfterLast('.', "").uppercase().takeIf { it in KINDS }
    private val KINDS = setOf("MP3", "M4A", "OGG", "OPUS", "FLAC")

    /** At least one song will be repacked first (worth a "preparing…" note). */
    fun needsRepack(recs: List<Recording>): Boolean = recs.any { AacToM4a.needed(it) }
}
