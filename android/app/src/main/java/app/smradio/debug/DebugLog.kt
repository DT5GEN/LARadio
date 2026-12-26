package app.smradio.debug

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import app.smradio.APP_VERSION
import app.smradio.R
import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Application-wide event log ("observability"): player events, commands, connections, network, sync, button presses.
 * It records always (cheap ring buffer + a rotating file that survives crashes); the debug mode only decides
 * whether the UI shows it. INFO = normal (green), WARN / ERROR = something is off (amber).
 */
object DebugLog {
    enum class Level(val letter: Char) { INFO('I'), WARN('W'), ERROR('E') }

    class Entry(val time: Long, val level: Level, val tag: String, val msg: String) {
        fun line(): String = if (tag == "prev") msg else "${TIME.format(Date(time))} ${level.letter} $tag: $msg"
    }

    private const val MAX = 4_000
    private const val FILE_LIMIT = 1_500_000L
    private val TIME = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val STAMP = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    private val lock = Any()
    private val buf = ArrayDeque<Entry>()
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "debuglog").apply { isDaemon = true } }
    private var dir: File? = null

    /** Bumped on every new entry; the UI samples it and then reads [recent]. */
    val version = MutableStateFlow(0L)
    val errors = MutableStateFlow(0)

    fun init(context: Context) {
        val d = File(context.filesDir, "logs").apply { mkdirs() }
        dir = d
        // bring the tail of the previous run back, so a crash or a restart does not erase the story
        try {
            val prev = File(d, "current.log")
            if (prev.exists()) {
                // the tail of the previous run plus every error / crash / exit-reason line of the earlier part
                val all = prev.readLines()
                val tailFrom = (all.size - 400).coerceAtLeast(0)
                val lines = all.filterIndexed { i, l -> i >= tailFrom || " E " in l || "CRASH" in l || " Exit:" in l }.takeLast(700)
                synchronized(lock) { lines.forEach { buf.addLast(Entry(0L, Level.INFO, "prev", it)) } }
            }
        } catch (_: Throwable) {
        }
        // what was said before the phone was unlocked had nowhere to be written
        val early = synchronized(lock) { buf.filter { it.tag != "prev" } }
        if (early.isNotEmpty()) writer.execute { runCatching { File(d, "current.log").appendText(early.joinToString("") { it.line() + "\n" }) } }
        i("App", "=== запуск приложения · $APP_VERSION · ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) ===")
    }

    fun i(tag: String, msg: String) = add(Level.INFO, tag, msg)
    fun w(tag: String, msg: String) = add(Level.WARN, tag, msg)
    fun e(tag: String, msg: String, t: Throwable? = null) =
        add(Level.ERROR, tag, if (t == null) msg else "$msg · ${t.javaClass.simpleName}: ${t.message}")

    private fun add(level: Level, tag: String, msg: String) {
        val e = Entry(System.currentTimeMillis(), level, tag, msg)
        synchronized(lock) {
            buf.addLast(e)
            while (buf.size > MAX) buf.removeFirst()
        }
        if (level != Level.INFO) errors.value = errors.value + 1
        when (level) {
            Level.INFO -> Log.i("SMR/$tag", msg)
            Level.WARN -> Log.w("SMR/$tag", msg)
            Level.ERROR -> Log.e("SMR/$tag", msg)
        }
        version.value = version.value + 1
        val d = dir ?: return
        writer.execute {
            try {
                val f = File(d, "current.log")
                if (f.length() > FILE_LIMIT) {
                    val old = File(d, "previous.log")
                    old.delete()
                    f.renameTo(old)
                }
                f.appendText(e.line() + "\n")
            } catch (_: Throwable) {
            }
        }
    }

    /** Last [n] lines restored from the previous run (what happened right before a crash). */
    fun previousTail(n: Int): List<String> = synchronized(lock) { buf.filter { it.tag == "prev" }.map { it.msg }.takeLast(n) }

    /** Last [n] entries, oldest first. */
    fun recent(n: Int, onlyProblems: Boolean = false): List<Entry> = synchronized(lock) {
        val src = if (onlyProblems) buf.filter { it.level != Level.INFO } else buf.toList()
        src.takeLast(n)
    }

    fun clear() {
        synchronized(lock) { buf.clear() }
        errors.value = 0
        version.value = version.value + 1
        dir?.let { d -> writer.execute { File(d, "current.log").writeText(""); File(d, "previous.log").delete() } }
    }

    /** Waits until everything is on disk (used from the crash handler). */
    fun flush() {
        try {
            writer.submit {}.get(1, java.util.concurrent.TimeUnit.SECONDS)
        } catch (_: Throwable) {
        }
    }

    /**
     * Entries of the last [minutes] minutes as text with a header describing the device and the app state.
     * "Everything" (a day or more) is the whole log kept on the phone — the two files of up to 1.5 MB each, not only
     * the last [MAX] lines held in memory (before D-122 "everything" stopped growing at those 4000 lines).
     */
    fun export(minutes: Int, header: String): String {
        if (minutes >= 24 * 60) exportFiles(header)?.let { return it }
        val since = System.currentTimeMillis() - minutes * 60_000L
        val everything = minutes >= 24 * 60
        val items = synchronized(lock) { buf.filter { it.tag != "prev" && it.time >= since } }
        // the previous run (what happened before a crash or a restart) is part of every export
        val prevAll = synchronized(lock) { buf.filter { it.tag == "prev" }.map { it.msg } }
        val prevKeep = if (everything) prevAll else prevAll.filterIndexed { i, l ->
            i >= prevAll.size - 80 || " E " in l || " W " in l || "CRASH" in l || " Exit:" in l
        }
        return buildString {
            appendLine("Santa Monica Radio — журнал за последние $minutes мин")
            appendLine("Сформирован: ${STAMP.format(Date())}")
            appendLine(header)
            appendLine("Записей: ${items.size}, ошибок и предупреждений: ${items.count { it.level != Level.INFO }}")
            appendLine("----")
            if (prevKeep.isNotEmpty()) {
                appendLine("--- конец предыдущего запуска (${prevKeep.size} строк) ---")
                prevKeep.forEach { appendLine(it) }
                appendLine("--- текущий запуск ---")
            }
            items.forEach { appendLine(it.line()) }
        }
    }

    /** The whole log on the phone: previous.log + current.log, with what span it covers. */
    private fun exportFiles(header: String): String? {
        val d = dir ?: return null
        flush()
        val lines = try {
            listOf("previous.log", "current.log").map { File(d, it) }.filter { it.exists() }.flatMap { it.readLines() }
        } catch (_: Throwable) {
            return null
        }
        if (lines.isEmpty()) return null
        val span = LogSpan.of(lines)
        return buildString {
            appendLine("Santa Monica Radio — весь журнал, который хранится на телефоне (до 3 МБ, старое удаляется)")
            span?.let { appendLine("С ${it.from} по ${it.to} · строк: ${it.lines} (в строках только время, без даты; несколько дней идут подряд)") }
            appendLine("Сформирован: ${STAMP.format(Date())}")
            appendLine(header)
            appendLine("----")
            lines.forEach { appendLine(it) }
        }
    }

    /** Writes the export to a file and opens the system share sheet (Telegram, mail, Drive...). */
    fun share(context: Context, minutes: Int, header: String) {
        i("Debug", "отправка журнала за $minutes мин")
        val text = export(minutes, header)
        val dir = File(context.cacheDir, "logs").apply { mkdirs() }
        dir.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 24 * 3_600_000L) it.delete() }
        val name = "smradio-log-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".txt"
        val file = File(dir, name).apply { writeText(text) }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".logs", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, context.getString(R.string.log_share_chooser)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
