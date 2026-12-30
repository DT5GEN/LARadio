package app.smradio.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import app.smradio.R
import app.smradio.debug.DebugLog

/** Hands files over to the window of the phone where the listener chooses the app; no app is chosen here (D-241). */
object Sending {
    /** The exact kind when all files are alike: some apps take "audio/mpeg" and refuse a vague "audio" of any kind. */
    fun typeOf(names: List<String>): String = names.map(::kindOf).distinct().singleOrNull() ?: ANY_AUDIO

    private fun kindOf(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "aac" -> "audio/aac"
        "ogg", "opus" -> "audio/ogg"
        "flac" -> "audio/flac"
        "mp4" -> VIDEO
        else -> ANY_AUDIO
    }

    /** Returns an error text or null. */
    fun open(context: Context, uris: List<Uri>, type: String): String? {
        DebugLog.i("Share", "окно отправки: файлов ${uris.size}, $type")
        return try {
            context.startActivity(Intent.createChooser(intentOf(uris, type), context.getString(R.string.share_chooser)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            null
        } catch (t: Throwable) {
            DebugLog.e("Share", "не удалось открыть отправку", t)
            context.getString(R.string.share_failed)
        }
    }

    private fun intentOf(uris: List<Uri>, type: String): Intent {
        val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        // the right to read goes by the clip, and it has to name every file
        val clip = ClipData.newRawUri(null, uris[0])
        for (uri in uris.drop(1)) clip.addItem(ClipData.Item(uri))
        send.clipData = clip
        return send.setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    const val VIDEO = "video/mp4"
    private const val ANY_AUDIO = "audio/*"
}
