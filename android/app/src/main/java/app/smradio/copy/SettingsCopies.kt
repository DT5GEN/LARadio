package app.smradio.copy

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import app.smradio.SongParts
import app.smradio.alarm.AlarmBook
import app.smradio.alarm.AlarmStore
import app.smradio.data.Prefs
import app.smradio.data.UserStationStore
import app.smradio.debug.DebugLog
import app.smradio.io.writeTextAtomically
import app.smradio.lyrics.FileSavedLyricsLibrary
import app.smradio.lyrics.SavedLyrics
import app.smradio.schedule.ScheduleStore
import app.smradio.text.Language
import app.smradio.text.LanguageChoice
import app.smradio.weather.SharedWeatherPrefs
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import java.io.File

/**
 * The settings gathered into a [SettingsCopy] and put back from one (D-236). Everything in the app reads its settings when
 * it starts and writes them when it likes, so a copy is not put under a running app: it waits in a file, the app starts
 * anew and takes it before anything else ([applyPending]). The settings that were there wait beside it for "undo".
 */
class SettingsCopies(
    private val app: Application,
    private val alarms: () -> AlarmStore,
    private val language: () -> LanguageChoice,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** What the app has to say after it started anew. */
    enum class Said { RESTORED, UNDONE, FAILED }

    private val dir = File(app.noBackupFilesDir, "settings-copy")
    private val pending = File(dir, "pending.json")
    private val before = File(dir, "before.json")
    private val said = File(dir, "said")
    private val tried = File(dir, "tried")

    private val json = Json { ignoreUnknownKeys = true }
    private val textsOf = ListSerializer(SavedLyrics.serializer())

    fun read(text: String): SettingsCopy.Read = SettingsCopy.read(text) { runCatching { json.decodeFromJsonElement(textsOf, it) }.isSuccess }

    /** All of it as it is kept now. Blocking (disk). */
    suspend fun collect(): SettingsCopy {
        val values = HashMap<String, Any>()
        values += Prefs(app).kept(SettingsCopy.KEYS.filter { it.store == CopyStore.SETTINGS })
        for (k in SettingsCopy.KEYS) stored(k.store)?.all?.get(k.name)?.let { values[k.id] = it }
        // the city of the first start is of the language of that phone: on another one it would be another
        SharedWeatherPrefs(app).city.let { values += mapOf("weather.name" to it.name, "weather.country" to it.country, "weather.lat" to it.lat.toFloat(), "weather.lon" to it.lon.toFloat()) }
        values[SettingsCopy.LANGUAGE.id] = language().chosen?.tag.orEmpty()
        return SettingsCopy(
            version = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull().orEmpty(), timeMs = now(), values = values,
            stations = UserStationStore(app).load(),
            alarms = alarms().items.value.filter { it.id != AlarmBook.AGAIN },
            plans = ScheduleStore(app).items.value,
            texts = json.encodeToJsonElement(textsOf, texts().items.value.filter { !it.auto }) as JsonArray,
        )
    }

    /** The copy as a file, looked at once more: one that could not be read again is worse than none. Null: it cannot. */
    suspend fun file(): String? = collect().encode().takeIf { text ->
        (read(text) as? SettingsCopy.Read.Bad)?.let { DebugLog.e(TAG, "собранная копия не читается: ${it.why}") } == null
    }

    /** Keeps what is there now and leaves [copy] for the next start. */
    suspend fun leave(copy: SettingsCopy) {
        dir.mkdirs()
        before.writeTextAtomically(requireNotNull(file()) { "the present settings cannot be kept" })
        said.writeText(Said.RESTORED.name)
        tried.delete()
        pending.writeTextAtomically(copy.encode())
        DebugLog.i(TAG, "копия от ${copy.version} ждёт перезапуска: значений ${copy.values.size}, избранных ${copy.favorites}, станций ${copy.stations.size}, будильников ${copy.alarms.size}, расписание ${copy.plans.size}, текстов ${copy.texts.size}")
    }

    /** The settings from before are left for the next start; false: there are none. */
    fun leaveBefore(): Boolean {
        if (!before.isFile) return false
        said.writeText(Said.UNDONE.name)
        tried.delete()
        return before.renameTo(pending).also { DebugLog.i(TAG, "отмена восстановления: прежние настройки ждут перезапуска, $it") }
    }

    /** At the start of the process, before anything has read the settings. */
    fun applyPending() {
        if (!pending.isFile) return
        try {
            // it did not live through the last try
            if (tried.exists()) error("the last try was not finished")
            tried.createNewFile()
            runBlocking { put(copyIn(pending)) }
            DebugLog.i(TAG, "настройки из копии применены")
        } catch (t: Throwable) {
            DebugLog.e(TAG, "копия не применилась, возвращаю прежние настройки", t)
            said.writeText(Said.FAILED.name)
            if (before.isFile) runCatching { runBlocking { put(copyIn(before)) } }.onFailure { DebugLog.e(TAG, "и прежние не вернулись", it) }
            before.delete()
        }
        pending.delete()
        tried.delete()
    }

    private fun copyIn(file: File): SettingsCopy = (read(file.readText()) as SettingsCopy.Read.Good).copy

    /** What to say once; [heard] ends it. */
    fun toSay(): Said? = if (!said.isFile || pending.isFile) null else Said.entries.find { it.name == said.readText() }

    val canUndo: Boolean get() = before.isFile && !pending.isFile && now() - before.lastModified() < UNDO_MS

    fun heard() { said.delete() }

    private suspend fun put(copy: SettingsCopy) {
        Prefs(app).put(SettingsCopy.KEYS.filter { it.store == CopyStore.SETTINGS }, copy)
        for (store in CopyStore.entries) stored(store)?.edit(commit = true) { for (k in SettingsCopy.KEYS) if (k.store == store) put(k, copy[k]) }
        UserStationStore(app).save(copy.stations)
        texts().replaceOwn(json.decodeFromJsonElement(textsOf, copy.texts))
        ScheduleStore(app).replace(copy.plans)
        alarms().replace(copy.alarmsNow(now()))
        copy[SettingsCopy.LANGUAGE]?.let { tag -> Language.of(tag as String).let { if (it != language().chosen) language().choose(it) } }
    }

    private fun SharedPreferences.Editor.put(key: CopyKey<*>, value: Any?) {
        when (value) {
            is String -> putString(key.name, value)
            is Boolean -> putBoolean(key.name, value)
            is Int -> putInt(key.name, value)
            is Float -> putFloat(key.name, value)
            is Set<*> -> putStringSet(key.name, value.map { it.toString() }.toSet())
            else -> remove(key.name)
        }
    }

    private fun stored(store: CopyStore): SharedPreferences? = when (store) {
        CopyStore.DISPLAY -> "display"
        CopyStore.AUDIO -> "audio"
        CopyStore.WEATHER -> "weather"
        CopyStore.TRANSLATION -> "translation"
        CopyStore.PLAYBACK -> "playback"
        CopyStore.ICON -> "app-icon"
        // DataStore, and the language, which the phone keeps itself
        CopyStore.SETTINGS, CopyStore.LANGUAGE -> null
    }?.let { app.getSharedPreferences(it, Context.MODE_PRIVATE) }

    private fun texts() = FileSavedLyricsLibrary(File(app.filesDir, SongParts.SAVED_LYRICS), { DebugLog.i(TAG, it) })

    companion object {
        const val TAG = "Copy"
        private const val UNDO_MS = 24 * 3_600_000L
    }
}
