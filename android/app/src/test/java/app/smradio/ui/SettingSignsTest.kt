package app.smradio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.smradio.data.ScanState
import app.smradio.data.Settings
import app.smradio.playback.OtherAudio
import app.smradio.update.LookAnswer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A sign before the name of every setting and a line of dots under it (D-234). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w384dp-h832dp-xhdpi")
class SettingSignsTest {
    @get:Rule val compose = createComposeRule()

    private fun settings() = compose.setContent {
        SettingsScreen(
            settings = Settings(crt = 3), sleepEnd = null, onQuality = {}, onBuffer = {}, onSleep = {}, onCrt = {}, onRecMode = {}, scan = ScanState(),
            onHealthScan = {}, onHideDead = {}, onScanNow = {}, onStopScan = {}, onDebug = {}, onOpenLog = {}, onShareLog = {}, onCountries = {},
            onAdmin = {}, onBack = {}, otherAudio = OtherAudio.Mode.PAUSE, looks = { LookSettings(InterfaceLook()) },
            copy = { CopySettings(CopyButtons({}, {}, null)) },
            updates = { UpdateSettings(true, null as LookAnswer?, {}, {}) },
        )
    }

    private val named = SemanticsMatcher("a heading with a line") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("sign-") == true }
    private fun signs() = compose.onAllNodes(named, useUnmergedTree = true).fetchSemanticsNodes().map { it.config[SemanticsProperties.TestTag].removePrefix("sign-") }

    @Test fun `every setting has its own sign, in the order of the screen`() {
        settings()
        assertEquals(
            listOf(
                "LANGUAGE", "PALETTE", "DIAL", "HEART", "DIGITS", "SIDES", "TV", "PHOTO", "CLOUD", "NOTE", "BOOMBOX", "GLOBE",
                "BARS", "BUFFER", "SPEAKER", "REC", "MOON", "BELL", "GLOBE", "LENS", "STAR", "CONSOLE", "FOLDER", "DISK",
            ),
            signs(),
        )
    }

    @Test fun `the name is a heading, the sign says nothing`() {
        settings()
        assertTrue(compose.onNodeWithText("СЕРДЕЧКИ").fetchSemanticsNode().config.contains(SemanticsProperties.Heading))
        for (n in compose.onAllNodes(named, useUnmergedTree = true).fetchSemanticsNodes()) assertNull(n.config.getOrNull(SemanticsProperties.ContentDescription))
        // a choice inside a setting has neither
        assertTrue(!compose.onNodeWithText("ПОСЛЕ МУЗЫКИ И YOUTUBE").fetchSemanticsNode().config.contains(SemanticsProperties.Heading))
    }

    @Test fun `the signs are drawings of even rows`() {
        for (s in SettingSign.entries) {
            assertEquals("$s", 1, s.rows.map { it.length }.distinct().size)
            assertTrue("$s ${s.rows[0].length}x${s.rows.size}", s.rows.size in 8..14 && s.rows[0].length <= 27)
            assertTrue("$s", s.rows.all { row -> row.all { it == '#' || it == '.' } })
        }
        assertEquals(SettingSign.entries.size, SettingSign.entries.map { it.rows }.distinct().size)
    }

    @Test fun `a long name goes on in a second row and the line lies under the last one`() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f, 2f)) {
                Column(Modifier.width(300.dp).background(Bg).testTag("all")) { SettingHeading("БАСҚА ҚОЛДАНБА ДЫБЫС ШЫҒАРҒАНДА НЕ ІСТЕУ КЕРЕК", SettingSign.SPEAKER) }
            }
        }
        val text = compose.onNodeWithTag("setting-name", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("$text", text.bottom - text.top > 50.dp && text.right <= 300.dp)
        val map = compose.onNodeWithTag("all").captureToImage().asAndroidBitmap()
        val lit = Lit.toArgb()
        // the lowest row with bright dots goes from edge to edge, in dots
        val y = (map.height - 1 downTo 0).first { y -> (0 until map.width).any { map.getPixel(it, y) == lit } }
        val row = (0 until map.width).map { map.getPixel(it, y) == lit }
        assertTrue("$y ${text.bottom}", y / 2 >= text.bottom.value)
        assertTrue(row.indexOf(true) == 0 && row.lastIndexOf(true) > map.width - 8)
        assertTrue("dots", row.count { !it } > map.width / 8)
    }
}
