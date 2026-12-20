package app.smradio.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.smradio.ai.AiConfig
import app.smradio.ai.AiKinds
import app.smradio.ai.AiProfile
import app.smradio.ai.SongPrompts
import app.smradio.data.ScanState
import app.smradio.data.Settings
import app.smradio.lyrics.LrcLine
import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.Song
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** AI functions for a listener without a key: the buttons are there and explain what is needed and where to add it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w411dp-h891dp")
class AiKeyTest {
    @get:Rule val compose = createComposeRule()

    private val events = mutableListOf<String>()
    private val song = Song("KAZKA", "Плакала")
    private val needKey = "Для этого нужен свой ключ"

    private fun lyrics(aiReady: Boolean, notes: NoteState = NoteState()) = compose.setContent {
        LyricsScreen(
            state = LyricsState(song = song, lyrics = Lyrics(lines = List(6) { LrcLine(it * 4_000L, "Line $it") }, plain = null, instrumental = false)),
            offsetMs = 0, position = { null }, playing = { false }, landscape = false,
            onShift = {}, onSetOffset = {}, onRetry = {}, onBack = {},
            notes = notes, onNote = { events += it.name }, onNoteAgain = { events += "again" },
            translation = TranslationState("ru"), onEngine = { events += it },
            aiReady = aiReady, onAddKey = { events += "add key" },
        )
    }

    private fun window(shown: Boolean) = compose.onNodeWithText(needKey, substring = true).run { if (shown) assertExists() else assertDoesNotExist() }

    @Test fun `without a key the meaning of the song explains what is needed`() {
        lyrics(aiReady = false)
        window(false)
        compose.onNodeWithText("СМЫСЛ ПЕСНИ", substring = true).performClick()
        window(true)
        compose.onNodeWithText("Готовый вариант без своего ключа — в планах.").assertExists()
        compose.onNodeWithText("ПОЗЖЕ").performClick()
        window(false)
        assertEquals("nothing was asked", emptyList<String>(), events)
    }

    @Test fun `add a key opens the services`() {
        lyrics(aiReady = false)
        compose.onNodeWithText("ПОДРОБНЫЙ РАЗБОР", substring = true).performClick()
        compose.onNodeWithText("ДОБАВИТЬ КЛЮЧ").performClick()
        window(false)
        assertEquals(listOf("add key"), events)
    }

    @Test fun `without a key the AI translation explains too and stays on the phone`() {
        lyrics(aiReady = false)
        compose.onNodeWithText("ПЕРЕВОД", substring = true).performClick()
        compose.onNodeWithText("✦ ИИ").performClick()
        window(true)
        assertEquals(emptyList<String>(), events)
    }

    @Test fun `with a service the buttons work at once`() {
        lyrics(aiReady = true)
        compose.onNodeWithText("СМЫСЛ ПЕСНИ", substring = true).performClick()
        compose.onNodeWithText("ПЕРЕВОД", substring = true).performClick()
        compose.onNodeWithText("✦ ИИ").performClick()
        window(false)
        assertEquals(listOf(SongPrompts.Kind.GIST.name, TranslationViewModel.ENGINE_AI), events)
    }

    @Test fun `an answer kept from before opens without a key`() {
        lyrics(aiReady = false, notes = NoteState(ready = setOf(SongNotesViewModel.keyOf(SongPrompts.Kind.GIST, song, "ru"))))
        compose.onNodeWithText("СМЫСЛ ПЕСНИ", substring = true).performClick()
        window(false)
        assertEquals(listOf(SongPrompts.Kind.GIST.name), events)
    }

    @Test fun `asking again without a key explains too`() {
        lyrics(aiReady = false, notes = NoteState(kind = SongPrompts.Kind.GIST, error = app.smradio.text.UiText.Raw("x")))
        compose.onNodeWithText("↻ ЗАНОВО").performClick()
        window(true)
        assertEquals(emptyList<String>(), events)
    }

    @Test fun `the settings lead to the AI services`() {
        compose.setContent {
            SettingsScreen(
                settings = Settings(), sleepEnd = null, onQuality = {}, onBuffer = {}, onSleep = {}, onCrt = {}, onRecMode = {}, scan = ScanState(),
                onHealthScan = {}, onHideDead = {}, onScanNow = {}, onStopScan = {}, onDebug = {}, onOpenLog = {}, onShareLog = {}, onCountries = {},
                onAdmin = {}, onBack = {}, aiCount = 2, onAi = { events += "ai" },
            )
        }
        compose.onNodeWithText("ИИ-сервисы →", substring = true).performScrollTo().performClick()
        assertEquals(listOf("ai"), events)
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val version = app.packageManager.getPackageInfo(app.packageName, 0).versionName
        compose.onNodeWithText("Santa Monica Radio · v$version").assertExists()
    }

    private fun services(showRoutes: Boolean, vararg profiles: AiProfile) = compose.setContent {
        AiServicesScreen(
            config = AiConfig(profiles.toList()), tests = emptyMap(), onAdd = { _, _, _, _, _, _ -> null }, onRemove = {}, onMove = { _, _ -> },
            onTest = { events += "test $it" }, onRoute = {}, onRouteAll = {}, onAutoOpen = {}, onBack = {}, showRoutes = showRoutes,
        )
    }

    private val gemini = AiProfile("g", "Gemini", AiKinds.GEMINI, "https://g", "a-long-secret-key", "m")
    private val routeWords = listOf("VPN", "ПУТЬ", "НАПРЯМУЮ", "прокси", "403")

    @Test fun `the ordinary screen does not mention the way of the requests`() {
        services(showRoutes = false, gemini)
        for (w in routeWords) compose.onNodeWithText(w, substring = true, ignoreCase = true).assertDoesNotExist()
        compose.onNodeWithText("ПРОВЕРИТЬ").performScrollTo().performClick()
        assertEquals(listOf("test g"), events)
        compose.onNodeWithText("a-long-secret-key", substring = true).assertDoesNotExist()
    }

    @Test fun `the window and the empty form advise the same service`() {
        // Gemini does not work in Russia and Ukraine, and Russia is the first tab of a new install (D-175)
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        assertEquals("OpenRouter", AiKinds.ALL.first().label)
        org.junit.Assert.assertTrue("OpenRouter" in context.getString(app.smradio.R.string.ai_key_window_text))
        services(showRoutes = false)
        compose.onNodeWithText(context.getString(app.smradio.R.string.ai_hint_openrouter)).assertExists()
    }

    @Test fun `every service tells where to get its key`() {
        services(showRoutes = false)
        for (k in AiKinds.ALL.filter { it.keyPage.isNotEmpty() }) {
            compose.onNodeWithText(k.label).performScrollTo().performClick()
            compose.onNodeWithText("1. ", substring = true).assertExists()
            compose.onNodeWithText("ОТКРЫТЬ СТРАНИЦУ КЛЮЧЕЙ", substring = true).assertExists()
        }
        compose.onNodeWithText(AiKinds.of(AiKinds.OPENAI).label).performScrollTo().performClick()
        compose.onNodeWithText("ОТКРЫТЬ СТРАНИЦУ КЛЮЧЕЙ", substring = true).assertDoesNotExist()
    }

    @Test fun `from the hidden menu the way of the requests is there`() {
        services(showRoutes = true, gemini)
        compose.onNodeWithText("ПУТЬ ЗАПРОСОВ").assertExists()
        compose.onNodeWithText("ПУТЬ: АВТО").assertExists()
    }
}
