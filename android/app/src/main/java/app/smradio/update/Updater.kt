package app.smradio.update

import app.smradio.debug.DebugLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.coroutines.coroutineContext

/** What the phone remembers of updates. */
interface UpdateStore {
    /** "check for updates" of the settings */
    var on: Boolean
    var looked: Long
    var later: Long
    /** the last update.json with something newer */
    var known: String?
    /** the build number that was given to the system to install, 0: none */
    var installing: Long
}

/** The phone and the app as an update sees them. */
interface UpdatePhone {
    val version: String
    val mine: Installed
    fun kind(): FileKind
    fun online(): Boolean
    fun unmetered(): Boolean
    fun free(): Long
    fun appIn(file: File): Installed?
    /** may the app install at all: a permission of the settings of the phone */
    fun mayInstall(): Boolean
    fun hold(): InstallHold?
    fun plays(): Boolean
    fun seen(): Boolean
    fun install(file: File, size: Long)
}

/** What the button of the settings says; nothing when something newer was found. */
enum class LookAnswer { LOOKING, NEWEST, NO_NET, NO_ANSWER, OFF }

enum class UpdateStage {
    OFFER, LOADING, CHECKING,
    /** the phone has to allow it first */
    PERMISSION,
    /** the right file is here */
    READY,
    INSTALLING,
}

enum class UpdateProblem { NET, METERED, SERVER, NO_SPACE, DAMAGED, WRONG_FILE, OTHER_KEY, RECORDING, SHOW_SOON, ALARM_SOON, REFUSED, FAILED }

/** What the system said of the file. */
enum class InstallAnswer { REFUSED, NO_SPACE, CONFLICT, INVALID, FAILED }

data class UpdateState(
    /** something newer than the installed version */
    val info: UpdateInfo? = null,
    val on: Boolean = true,
    /** LATER was pressed today */
    val quiet: Boolean = false,
    /** the window */
    val open: Boolean = false,
    val stage: UpdateStage = UpdateStage.OFFER,
    val percent: Int = 0,
    val problem: UpdateProblem? = null,
    val answer: LookAnswer? = null,
    /** the version that runs now, right after an update: what is new in it is told once */
    val fresh: UpdateInfo? = null,
) {
    /** is the floppy disk at the clock */
    val sign: Boolean get() = on && info != null
    val moves: Boolean get() = sign && !quiet
}

/**
 * Updates of the app (D-231): looks once a day whether something newer is out, and after a press downloads the file, checks
 * it and gives it to the system. Lives as long as the process: a turn or another app does not stop the download.
 */
class Updater(
    http: OkHttpClient,
    private val store: UpdateStore,
    private val phone: UpdatePhone,
    private val dir: File,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** not in a debug build */
    private val enabled: () -> Boolean = { true },
    /** debug tools: read instead of the page */
    private val fake: () -> String? = { null },
    private val clock: () -> Long = System::currentTimeMillis,
    /** a download has begun: the process must live until it is over */
    private val keepAlive: () -> Unit = {},
) {
    private val http = http.newBuilder().followSslRedirects(false).build()
    private val _state = MutableStateFlow(UpdateState(info = if (enabled()) store.known?.let(::newer) else null, on = store.on, quiet = UpdateTime.quiet(clock(), store.later), fresh = if (enabled()) store.known?.let(UpdateInfo::parse)?.takeIf { it.versionCode == phone.mine.versionCode } else null))
    val state: StateFlow<UpdateState> = _state.asStateFlow()
    val version: String get() = phone.version
    private var work: Job? = null
    private var looking: Job? = null
    @Volatile private var call: Call? = null
    /** begun where megabytes are not counted */
    private var free = false

    init {
        // neither newer nor what has just been installed: kept by an app that compared only the builds (D-267)
        if (enabled() && store.known != null && _state.value.info == null && _state.value.fresh == null) store.known = null
    }

    private fun newer(text: String): UpdateInfo? = UpdateInfo.parse(text)?.takeIf { it.newerThan(phone.version, phone.mine.versionCode) }

    fun file(info: UpdateInfo): UpdateFile = info.file(phone.kind())
    fun unmetered() = phone.unmetered()

    // ---- is there one

    fun setOn(on: Boolean) {
        DebugLog.i(TAG, "проверять обновления: $on")
        store.on = on
        _state.update { it.copy(on = on) }
        if (on) lookIfDue()
    }

    /** Once a day while the app is on screen; without a net and without an answer nothing is said. */
    fun lookIfDue() {
        _state.update { it.copy(quiet = UpdateTime.quiet(clock(), store.later)) }
        if (enabled() && store.on && UpdateTime.due(clock(), store.looked) && phone.online()) look(byHand = false)
    }

    fun lookNow() {
        when {
            !enabled() -> answer(LookAnswer.OFF)
            !phone.online() -> answer(LookAnswer.NO_NET)
            else -> { answer(LookAnswer.LOOKING); look(byHand = true) }
        }
    }

    private fun answer(a: LookAnswer?) = _state.update { it.copy(answer = a) }

    private fun look(byHand: Boolean) {
        looking?.cancel()
        looking = scope.launch {
            val text = try {
                fake() ?: withContext(io) { http.newCall(Request.Builder().url(ADDRESS).build()).execute().use { r -> if (r.isSuccessful) r.body?.source()?.let { it.request(MOST); it.buffer.snapshot(minOf(it.buffer.size, MOST).toInt()).utf8() } else null } }
            } catch (e: IOException) {
                DebugLog.w(TAG, "не узнала, есть ли обновление: ${e.message}")
                null
            }
            val read = text?.let(UpdateInfo::parse)
            if (read == null) {
                if (text != null) DebugLog.w(TAG, "update.json не разобран: ${text.take(120)}")
                if (byHand) answer(LookAnswer.NO_ANSWER)
                return@launch
            }
            store.looked = clock()
            val info = read.takeIf { it.newerThan(phone.version, phone.mine.versionCode) }
            DebugLog.i(TAG, "вышла ${read.version} (${read.versionCode}), стоит ${phone.version} (${phone.mine.versionCode})" + if (info != null) ": есть обновление" else "")
            // what is new in this very version is kept until it is read
            store.known = info?.source ?: _state.value.fresh?.source
            _state.update {
                // what is being downloaded or installed now is not replaced under way
                if (it.stage != UpdateStage.OFFER && it.info != null) it.copy(open = it.open || byHand, answer = null)
                else it.copy(info = info, answer = if (info == null && byHand) LookAnswer.NEWEST else null, open = it.open && info != null || byHand && info != null)
            }
        }
    }

    /** Debug tools: the made-up version is switched off. */
    fun forget() {
        cancel()
        store.known = null
        store.later = 0
        _state.update { it.copy(info = null, open = false, quiet = false) }
    }

    // ---- the window

    fun open() {
        if (_state.value.info == null) return
        DebugLog.i(TAG, "окно обновления")
        // the question of the system went away without an answer
        _state.update { it.copy(open = true, stage = if (it.stage == UpdateStage.INSTALLING) UpdateStage.READY else it.stage) }
    }

    fun close() = _state.update { it.copy(open = false) }

    fun later() {
        DebugLog.i(TAG, "позже")
        store.later = clock()
        _state.update { it.copy(open = false, quiet = true) }
    }

    /** UPDATE, GO ON, INSTALL: the next step from where it stands. */
    fun go() {
        if (work?.isActive == true) return
        val info = _state.value.info ?: return
        val pressed = _state.value.stage == UpdateStage.READY
        free = phone.unmetered()
        work = scope.launch {
            val file = File(dir, "${info.versionCode}.apk")
            if (!pressed || !file.exists()) {
                if (!load(info, file)) return@launch
                if (!check(info, file)) return@launch
            }
            install(info, file, pressed)
        }
    }

    /** The listener is back from the settings of the phone. */
    fun back() {
        val now = _state.value
        val info = now.info ?: return
        if (now.stage != UpdateStage.PERMISSION || !phone.mayInstall() || work?.isActive == true) return
        DebugLog.i(TAG, "установка разрешена")
        work = scope.launch { install(info, File(dir, "${info.versionCode}.apk"), pressed = false) }
    }

    fun cancel() {
        DebugLog.i(TAG, "скачивание отменено")
        val was = work
        was?.cancel()
        call?.cancel()
        work = scope.launch {
            was?.join()
            clean()
            put(UpdateStage.OFFER)
        }
    }

    private fun put(stage: UpdateStage, problem: UpdateProblem? = null) {
        if (problem != null) DebugLog.w(TAG, "$stage: $problem") else DebugLog.i(TAG, "$stage")
        _state.update { it.copy(stage = stage, problem = problem) }
    }

    // ---- the download

    private suspend fun load(info: UpdateInfo, file: File): Boolean {
        val what = file(info)
        dir.mkdirs()
        clean(except = file.name)
        // the system copies the file to install it
        if (phone.free() < what.size * 2 - file.length() + SPARE) { put(UpdateStage.OFFER, UpdateProblem.NO_SPACE); return false }
        _state.update { it.copy(percent = Resume.percent(file.length(), what.size)) }
        put(UpdateStage.LOADING)
        keepAlive()
        DebugLog.i(TAG, "скачиваю ${what.url}, ${what.size} байт, есть ${file.length()}, сеть ${if (free) "безлимитная" else "лимитная"}")
        var tries = 0
        while (true) {
            val before = file.length()
            val problem = try {
                part(what, file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                coroutineContext.ensureActive()
                DebugLog.w(TAG, "обрыв на ${file.length()}: ${e.message}")
                if (phone.free() < SPARE / 10) UpdateProblem.NO_SPACE else null
            }
            if (file.length() == what.size) return true
            if (file.length() > before) tries = 0
            if (problem != null || tries == WAITS.size) { put(UpdateStage.OFFER, problem ?: UpdateProblem.NET); return false }
            delay(WAITS[tries++])
            if (free && phone.online() && !phone.unmetered()) { put(UpdateStage.OFFER, UpdateProblem.METERED); return false }
        }
    }

    /** One answer of the server, to its end; what goes wrong for good, null: it may be asked again. */
    private suspend fun part(what: UpdateFile, file: File): UpdateProblem? = withContext(io) {
        val have = Resume.from(file.length(), what.size)
        if (have == what.size) return@withContext null
        val asked = http.newCall(Request.Builder().url(what.url).header("Accept-Encoding", "identity").apply { if (have > 0) header("Range", "bytes=$have-") }.build())
        call = asked
        asked.execute().use { r ->
            val from = Resume.accepted(r.code, r.header("Content-Range"), have, what.size)
            if (from == null) {
                DebugLog.w(TAG, "сервер ответил ${r.code}, ${r.header("Content-Range")}")
                file.delete()
                return@withContext if (r.code in 400..499 && r.code != 416 && r.code != 429) UpdateProblem.SERVER else null
            }
            var at: Long = from
            FileOutputStream(file, from > 0).use { out ->
                val source = r.body!!.source()
                val part = ByteArray(1 shl 16)
                while (true) {
                    coroutineContext.ensureActive()
                    val n = source.read(part)
                    if (n < 0) break
                    at += n
                    // longer than promised: another file
                    if (at > what.size) break
                    out.write(part, 0, n)
                    val percent = Resume.percent(at, what.size)
                    if (percent != _state.value.percent) _state.update { it.copy(percent = percent) }
                }
            }
            if (at > what.size) { file.delete(); UpdateProblem.DAMAGED } else null
        }
    }

    private suspend fun check(info: UpdateInfo, file: File): Boolean {
        put(UpdateStage.CHECKING)
        val wrong = withContext(io) { FileCheck.of(file(info), info.versionCode, file.length(), { FileCheck.sha256(file) }, { phone.appIn(file) }, phone.mine) } ?: return true
        DebugLog.w(TAG, "файл не подошёл: $wrong")
        file.delete()
        put(
            UpdateStage.OFFER,
            when (wrong) {
                FileCheck.DAMAGED -> UpdateProblem.DAMAGED
                FileCheck.OTHER_KEY -> UpdateProblem.OTHER_KEY
                FileCheck.OTHER_APP, FileCheck.OLDER -> UpdateProblem.WRONG_FILE
            },
        )
        return false
    }

    // ---- the install

    /** [pressed]: INSTALL, under the words that the music will stop. The app closes: never over a recording or before an alarm. */
    private suspend fun install(info: UpdateInfo, file: File, pressed: Boolean) {
        if (!phone.mayInstall()) return put(UpdateStage.PERMISSION)
        val problem = when (phone.hold()) {
            InstallHold.RECORDING -> UpdateProblem.RECORDING
            InstallHold.SHOW_SOON -> UpdateProblem.SHOW_SOON
            InstallHold.ALARM_SOON -> UpdateProblem.ALARM_SOON
            null -> null
        }
        if (problem != null || !pressed && (phone.plays() || !phone.seen())) return put(UpdateStage.READY, problem)
        put(UpdateStage.INSTALLING)
        store.installing = info.versionCode
        try {
            withContext(io) { phone.install(file, file.length()) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DebugLog.e(TAG, "файл не передан системе", e)
            answered(if (phone.free() < SPARE) InstallAnswer.NO_SPACE else InstallAnswer.FAILED)
        }
    }

    /** The system did not install it. */
    fun answered(answer: InstallAnswer) {
        store.installing = 0
        when (answer) {
            InstallAnswer.REFUSED -> put(UpdateStage.READY, UpdateProblem.REFUSED)
            InstallAnswer.NO_SPACE -> put(UpdateStage.READY, UpdateProblem.NO_SPACE)
            InstallAnswer.FAILED -> put(UpdateStage.READY, UpdateProblem.FAILED)
            InstallAnswer.CONFLICT -> { clean(); put(UpdateStage.OFFER, UpdateProblem.OTHER_KEY) }
            InstallAnswer.INVALID -> { clean(); put(UpdateStage.OFFER, UpdateProblem.DAMAGED) }
        }
        _state.update { it.copy(open = true) }
    }

    /** The listener has read what is new in the version that runs. */
    fun read() {
        DebugLog.i(TAG, "что нового: прочитано")
        if (store.known == _state.value.fresh?.source) store.known = null
        _state.update { it.copy(fresh = null) }
    }

    /** After an update: the file goes; the version, once, when it came from here. */
    fun done(): String? {
        val here = store.installing == phone.mine.versionCode
        store.installing = 0
        clean()
        return phone.version.takeIf { here }
    }

    private fun clean(except: String? = null) { dir.listFiles()?.forEach { if (it.name != except) it.delete() } }

    companion object {
        const val TAG = "Update"
        const val ADDRESS = "https://dt5gen.github.io/LARadio/update.json"
        /** update.json is not longer */
        private const val MOST = 64_000L
        private const val SPARE = 50_000_000L
        /** before the next try after a break */
        private val WAITS = longArrayOf(1_000, 3_000, 10_000, 20_000, 30_000)
    }
}
