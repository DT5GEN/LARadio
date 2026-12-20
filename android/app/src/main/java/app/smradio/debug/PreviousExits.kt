package app.smradio.debug

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.edit
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One end of our process as Android remembers it, and what the app makes of it. */
// the numbers of the reasons are built in; the records themselves come only from Android 11 on
@SuppressLint("InlinedApi")
data class ExitRecord(val reason: Int, val timestamp: Long, val status: Int, val description: String?, val rssKb: Long, val importance: Int) {
    private val name: String
        get() = when (reason) {
            ApplicationExitInfo.REASON_CRASH -> "CRASH (Java)"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
            ApplicationExitInfo.REASON_ANR -> "ANR (приложение зависло)"
            ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY (убито из-за нехватки памяти)"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
            ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED (убито сигналом)"
            ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED (закрыто пользователем)"
            ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOPPED"
            ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
            ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INITIALIZATION_FAILURE"
            ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
            else -> "код $reason"
        }

    /** the app itself failed: the next start offers to send a report */
    val worthReport: Boolean
        get() = reason in listOf(
            ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE,
            ApplicationExitInfo.REASON_ANR, ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
        )

    /** an error in the log: the app failed or the system killed it */
    val bad: Boolean
        get() = worthReport || reason in listOf(
            ApplicationExitInfo.REASON_LOW_MEMORY, ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE, ApplicationExitInfo.REASON_SIGNALED,
        )

    /** Android keeps a trace of these */
    val hasTrace: Boolean get() = reason == ApplicationExitInfo.REASON_ANR || reason == ApplicationExitInfo.REASON_CRASH_NATIVE

    private val time: String get() = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date(timestamp))

    fun line(): String =
        "прошлый процесс завершён $time · $name · статус $status · ${description ?: "—"} · память ${rssKb / 1024} МБ · важность $importance"

    fun summary(): String = "Прошлый запуск закончился аварийно: $name · $time · ${description ?: "—"}"

    companion object {
        private val words = Regex("[\\x20-\\x7E]{8,}")

        /** Text for ANR, protobuf for a native crash: the readable runs (signal, library, function names). */
        fun readable(trace: ByteArray): String =
            words.findAll(String(trace, Charsets.ISO_8859_1)).joinToString(" | ") { it.value }.take(2500)
    }
}

/**
 * Android remembers why our previous processes ended (Java crash, native crash, ANR, killed for memory...). Writing
 * it into the log explains a "the app just closed" even when the app itself had no chance to write anything.
 */
class PreviousExits(private val context: Context) {
    fun log() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        try {
            logNew()
        } catch (t: Throwable) {
            DebugLog.e("Exit", "не удалось прочитать причины завершения процесса", t)
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun logNew() {
        val prefs = context.getSharedPreferences("exit-log", Context.MODE_PRIVATE)
        val seen = prefs.getLong("seen", 0L)
        val exits = context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(context.packageName, 0, 8)
            .filter { it.timestamp > seen }.sortedBy { it.timestamp }
        if (exits.isEmpty()) return
        // the last failure is the one to report
        var report: Pair<String, String>? = null
        for (info in exits) {
            val record = ExitRecord(info.reason, info.timestamp, info.status, info.description, info.rss, info.importance)
            if (record.bad) DebugLog.e("Exit", record.line()) else DebugLog.i("Exit", record.line())
            val trace = if (record.hasTrace) trace(info) else null
            if (trace != null) DebugLog.e("Exit", "след: $trace")
            if (record.worthReport) report = record.summary() to (trace ?: "")
        }
        report?.let { (summary, details) -> CrashReports.saveFromExit(context, summary, details) }
        prefs.edit { putLong("seen", exits.maxOf { it.timestamp }) }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun trace(info: ApplicationExitInfo): String? = try {
        info.traceInputStream?.use { ExitRecord.readable(it.readBytes().take(60_000).toByteArray()) }
    } catch (_: Throwable) {
        null
    }
}
