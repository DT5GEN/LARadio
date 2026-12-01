package app.smradio.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import app.smradio.R
import app.smradio.debug.DebugLog
import app.smradio.playback.rec.Recording

/** Sends saved songs to Telegram (the picker there has "Saved Messages" on top), or to any app when Telegram is not installed. */
object RecShare {
    private val TELEGRAM = listOf("org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram", "org.telegram.plus")

    /** Returns an error text or null. */
    fun share(context: Context, recs: List<Recording>): String? {
        val uris = recs.map { Uri.parse(it.uri) }.filter { it.scheme == "content" }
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
}
