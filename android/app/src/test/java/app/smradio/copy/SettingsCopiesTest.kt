package app.smradio.copy

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.smradio.alarm.Alarm
import app.smradio.alarm.AlarmStore
import app.smradio.data.Prefs
import app.smradio.data.Settings
import app.smradio.data.Station
import app.smradio.data.Stream
import app.smradio.data.UserStationStore
import app.smradio.display.DisplayPrefs
import app.smradio.lyrics.FileSavedLyricsLibrary
import app.smradio.lyrics.SavedLyrics
import app.smradio.playback.dsp.EqState
import app.smradio.schedule.RecPlan
import app.smradio.schedule.Repeat
import app.smradio.schedule.ScheduleStore
import app.smradio.text.Language
import app.smradio.text.LanguageChoice
import app.smradio.ui.UiPalette
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The settings go into a file and come back from it (D-236): all of them, or none. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SettingsCopiesTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val alarms by lazy { AlarmStore(app) }
    private val copies get() = SettingsCopies(app, { alarms }, { LanguageChoice(app) })
    private val dir = File(app.noBackupFilesDir, "settings-copy")
    private val texts get() = FileSavedLyricsLibrary(File(app.filesDir, "saved-lyrics.json"))

    private val alarm = Alarm(hour = 6, minute = 45, enabled = true, due = System.currentTimeMillis() + 3_600_000)
    private val plan = RecPlan("p", "kcrw", "KCRW", startMs = System.currentTimeMillis() + 86_400_000, durationMin = 30, repeat = Repeat.DAILY)
    private fun text(artist: String, auto: Boolean = false) = SavedLyrics(SavedLyrics.keyOf(artist, "song"), artist, "song", plain = "la la", auto = auto)

    @Before fun aPhoneInUse() = runBlocking {
        LanguageChoice(app).choose(Language.KK)
        Prefs(app).run {
            saveSelectedRegions(listOf("ge", "la"))
            favorites.first().forEach { toggleFavorite(it) }
            toggleFavorite("kcrw")
            saveSettings(Settings(crt = 3, hideDead = false))
            saveEq(EqState(true, listOf(1f, 2f, 3f, 4f, 5f)))
        }
        DisplayPrefs(app).run { palette = UiPalette.AMBER; likedPhotos = setOf("File:A.jpg"); clockBoard = true }
        UserStationStore(app).save(listOf(Station("own-1", "Mine", streams = listOf(Stream("https://a.b/c")))))
        ScheduleStore(app).replace(listOf(plan))
        alarms.replace(listOf(alarm))
        texts.save(text("starred")); texts.save(text("recorded", auto = true))
    }

    /** The settings on the disk are one for all tests of the process ([app.smradio.data.PrefsTest]). */
    @After fun aNewPhone() = runBlocking {
        Prefs(app).put(SettingsCopy.KEYS.filter { it.store == CopyStore.SETTINGS }, SettingsCopy("", 0, emptyMap()))
    }

    /** Everything else than what the copy has. */
    private fun change() = runBlocking {
        LanguageChoice(app).choose(null)
        Prefs(app).run { saveSelectedRegions(listOf("us")); toggleFavorite("kcrw"); toggleFavorite("power106"); saveSettings(Settings()); saveEq(EqState(false, List(5) { 0f })) }
        DisplayPrefs(app).run { palette = UiPalette.GREEN; likedPhotos = emptySet() }
        UserStationStore(app).save(emptyList())
        ScheduleStore(app).replace(emptyList())
        alarms.replace(emptyList())
        texts.remove(text("starred").key)
    }

    private fun isAsCopied() = runBlocking {
        assertEquals(Language.KK, LanguageChoice(app).chosen)
        assertEquals(listOf("ge", "la"), Prefs(app).selectedRegions.first())
        assertEquals(setOf("kcrw"), Prefs(app).favorites.first())
        assertEquals(3, Prefs(app).settings.first().crt)
        assertFalse(Prefs(app).settings.first().hideDead)
        assertEquals(EqState(true, listOf(1f, 2f, 3f, 4f, 5f)), Prefs(app).eq.first())
        assertEquals(UiPalette.AMBER, DisplayPrefs(app).palette)
        assertEquals(setOf("File:A.jpg"), DisplayPrefs(app).likedPhotos)
        assertEquals(listOf("own-1"), UserStationStore(app).load().map { it.id })
        assertEquals(listOf(plan), ScheduleStore(app).items.value)
        assertEquals(6 to 45, alarms.items.value.single().let { it.hour to it.minute })
        assertTrue(alarms.items.value.single().due!! > System.currentTimeMillis())
        assertEquals("the text of a recording of this phone stays", setOf("starred", "recorded"), texts.items.value.map { it.artist }.toSet())
    }

    private fun good(text: String) = (copies.read(text) as SettingsCopy.Read.Good).copy

    @Test fun `all of it comes back after a new start`() = runBlocking {
        val file = copies.file()!!
        change()
        copies.leave(good(file))
        assertEquals("nothing before the new start", UiPalette.GREEN, DisplayPrefs(app).palette)
        assertNull(copies.toSay())
        copies.applyPending()
        isAsCopied()
        assertEquals(SettingsCopies.Said.RESTORED, copies.toSay())
        copies.heard()
        assertNull(copies.toSay())
        assertTrue(copies.canUndo)
    }

    @Test fun `undone, the settings are those from before`() = runBlocking {
        val file = copies.file()!!
        change()
        val mine = copies.collect()
        copies.leave(good(file)); copies.applyPending()
        assertTrue(copies.leaveBefore())
        copies.applyPending()
        assertEquals(mine.values, copies.collect().values)
        assertEquals(emptyList<Alarm>(), alarms.items.value)
        assertEquals(SettingsCopies.Said.UNDONE, copies.toSay())
        assertFalse(copies.canUndo || copies.leaveBefore())
    }

    @Test fun `keys, the ways of the network and the log are never in the file`() = runBlocking {
        for (name in listOf("proxy.json", "ai.json", "xray/config.json", "logs/log.txt")) File(app.filesDir, name).apply { parentFile!!.mkdirs(); writeText("""{"key":"TOP-SECRET","url":"vless://TOP-SECRET"}""") }
        for (store in listOf("ai", "proxy", "display", "translation", "weather", "audio", "playback", "app-icon")) app.getSharedPreferences(store, Context.MODE_PRIVATE).edit().putString("api_key", "TOP-SECRET").commit()
        val text = copies.file()!!
        for (no in listOf("TOP-SECRET", "vless", "api_key", "clock_board", "recorded")) assertFalse(no, no in text)
        assertTrue("starred" in text && "kcrw" in text)
    }

    @Test fun `a file that cannot be read when the app starts changes nothing`() = runBlocking {
        val file = copies.file()!!
        change()
        val mine = copies.collect().values
        copies.leave(good(file))
        File(dir, "pending.json").writeText("half of {")
        copies.applyPending()
        assertEquals(mine, copies.collect().values)
        assertEquals(SettingsCopies.Said.FAILED, copies.toSay())
        assertFalse(copies.canUndo)
        assertFalse(File(dir, "pending.json").exists())
    }

    @Test fun `a start that broke off half way gives the settings from before`() = runBlocking {
        val file = copies.file()!!
        change()
        val mine = copies.collect().values
        copies.leave(good(file))
        File(dir, "tried").createNewFile()
        DisplayPrefs(app).palette = UiPalette.AMBER
        copies.applyPending()
        assertEquals(mine, copies.collect().values)
        assertEquals(SettingsCopies.Said.FAILED, copies.toSay())
    }

    @Test fun `without a copy a start changes nothing`() {
        copies.applyPending()
        assertNull(copies.toSay())
        assertFalse(copies.leaveBefore())
        isAsCopied()
        assertNotNull(runBlocking { copies.file() })
    }

    @Test fun `texts that are no texts spoil the file`() = runBlocking {
        val text = copies.file()!!
        assertTrue(text.contains("\"plain\""))
        assertEquals(SettingsCopy.Read.Bad(SettingsCopy.Wrong.DAMAGED), copies.read(text.replace("\"artist\"", "\"singer\"")))
    }
}
