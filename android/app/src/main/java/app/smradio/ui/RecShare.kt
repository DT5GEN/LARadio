package app.smradio.ui

import androidx.core.net.toUri
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import app.smradio.R
import app.smradio.debug.DebugLog
import app.smradio.playback.rec.Recording
import app.smradio.share.AacToM4a
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Sends saved songs to Telegram (the picker there has "Saved Messages" on top), or to any app when Telegram is not
 * installed. Raw .aac songs are first repacked into .m4a ([AacToM4a]): Telegram plays those in its own player.
 */
object RecShare {
    private val TELEGRAM = listOf("org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram", "org.telegram.plus")
    /** repacking is light, but one share stays bounded */
    const val MAX_FILES = 30

    /** Returns an error text or null. Repacks on a background thread; opens the share sheet on the main one. */
    suspend fun share(context: Context, recs: List<Recording>): String? {
        if (recs.size > MAX_FILES) return context.getString(R.string.share_too_many, MAX_FILES)
        val dir = File(context.cacheDir, "share")
        val uris = withContext(Dispatchers.IO) {
            AacToM4a.cleanup(dir)
            recs.mapNotNull { rec -> shareUri(context, rec, dir) }
        }
        if (uris.isEmpty()) return context.getString(R.string.share_unsupported)
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        intent.type = "audio/*"
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        val clip = ClipData.newRawUri("audio", uris[0])
        for (u in uris.drop(1)) clip.addItem(ClipData.Item(u))
        intent.clipData = clip
        val tg = TELEGRAM.firstOrNull { pkg ->
            try { context.packageManager.getPackageInfo(pkg, 0); true } catch (_: Throwable) { false }
        }
        DebugLog.i("Share", "отправка записей: ${uris.size} шт., ${if (tg != null) "Telegram ($tg)" else "системное меню"}")
        return try {
            if (tg != null) {
                try {
                    context.startActivity(Intent(intent).setPackage(tg))
                    return null
                } catch (t: Throwable) {
                    DebugLog.w("Share", "Telegram не принял: ${t.message}")
                }
            }
            context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_chooser)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            null
        } catch (t: Throwable) {
            DebugLog.e("Share", "не удалось открыть отправку", t)
            context.getString(R.string.share_failed)
        }
    }

    /** The file to send: an .aac repacked into .m4a, anything else as it is; null if it cannot be shared. */
    private fun shareUri(context: Context, rec: Recording, dir: File): Uri? {
        val original = rec.uri.toUri().takeIf { it.scheme == "content" } ?: return null
        if (!AacToM4a.needed(rec)) return original
        return try {
            val t0 = System.currentTimeMillis()
            val f = AacToM4a.convert(context, rec, dir)
            DebugLog.i("Share", "«${rec.title}»: .aac → .m4a за ${System.currentTimeMillis() - t0} мс, ${f.length() / 1024} КБ")
            FileProvider.getUriForFile(context, context.packageName + ".logs", f)
        } catch (t: Throwable) {
            DebugLog.w("Share", "«${rec.title}»: переупаковать в .m4a не удалось (${t.message}), отправляю .aac")
            original
        }
    }

    /** At least one song will be repacked first (worth a "preparing…" note). */
    fun needsRepack(recs: List<Recording>): Boolean = recs.any { AacToM4a.needed(it) }
}
