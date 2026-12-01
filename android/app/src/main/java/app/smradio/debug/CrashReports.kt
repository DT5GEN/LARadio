package app.smradio.debug

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import app.smradio.R
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A crash report that survives the crash: written when the app dies (Java exception) or reconstructed at the next start
 * from what Android recorded (native crash, freeze). At the next start the app offers to send it in one tap, so nobody
 * has to find and export a log by hand.
 */
object CrashReports {
    private const val NAME = "crash-pending.txt"

    private fun file(ctx: Context) = File(ctx.filesDir, NAME)

    /** Called from the uncaught-exception handler: must be quick and must not throw. */
    fun saveJava(ctx: Context, thread: Thread, e: Throwable, header: String) {
        try {
            val text = buildString {
                appendLine("Аварийное завершение (Java-исключение) в потоке ${thread.name}")
                appendLine("${e.javaClass.name}: ${e.message}")
                appendLine(STAMP.format(Date()))
                appendLine(header)
                appendLine("--- стек ---")
                appendLine(android.util.Log.getStackTraceString(e).take(6000))
                appendLine("--- последние строки журнала ---")
                DebugLog.recent(200).forEach { appendLine(it.line()) }
            }
            file(ctx).writeText(text)
        } catch (_: Throwable) {
        }
    }

    /** At the next start: a report built from Android's exit record, unless the crash handler already wrote one. */
    fun saveFromExit(ctx: Context, summary: String, details: String) {
        try {
            val f = file(ctx)
            if (f.exists()) return
            val text = buildString {
                appendLine(summary)
                appendLine(STAMP.format(Date()))
                if (details.isNotBlank()) { appendLine("--- подробности ---"); appendLine(details) }
                appendLine("--- последние строки журнала прошлого запуска ---")
                DebugLog.previousTail(200).forEach { appendLine(it) }
            }
            f.writeText(text)
        } catch (_: Throwable) {
        }
    }

    fun pending(ctx: Context): String? = try {
        file(ctx).takeIf { it.exists() && it.length() > 0 }?.readText()
    } catch (_: Throwable) { null }

    fun dismiss(ctx: Context) {
        try { file(ctx).delete() } catch (_: Throwable) { }
    }

    fun share(ctx: Context, text: String) {
        val dir = File(ctx.cacheDir, "logs").apply { mkdirs() }
        val name = "smradio-crash-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".txt"
        val f = File(dir, name).apply { writeText(text) }
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".logs", f)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, ctx.getString(R.string.crash_share_chooser)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private val STAMP = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
}
