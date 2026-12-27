package app.smradio.ui

import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.smradio.data.COUNTRIES
import app.smradio.text.Language
import app.smradio.text.speaking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every screen opens in every language, and nothing that has room in Russian is cut in another one. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w900dp-h900dp")
class LanguageScreensTest {
    @get:Rule val compose = createComposeRule()

    private var language by mutableStateOf(Language.RU)
    private val app = AppScreens()
    private var screen by mutableStateOf(0)

    @Test fun `every screen opens and holds its labels upright`() = all(lying = false)
    @Test fun `every screen opens and holds its labels lying`() = all(lying = true)

    private fun all(lying: Boolean) {
        app.landscape = lying
        compose.mainClock.autoAdvance = false
        val bodies = app.screens.values.toList()
        compose.setContent {
            val base = LocalContext.current
            // still the activity, with other texts
            val spoken = base.speaking(language)
            val context = remember(language) { object : ContextWrapper(base) { override fun getResources() = spoken.resources } }
            val config = Configuration(context.resources.configuration).apply { orientation = if (app.landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT }
            CompositionLocalProvider(LocalContext provides context, LocalResources provides context.resources, LocalConfiguration provides config, LocalPhoneState provides PhoneState(87)) {
                Box(Modifier.requiredSize(if (app.landscape) DpSize(832.dp, 384.dp) else DpSize(384.dp, 832.dp))) {
                    key(screen, language) { WithClock(shown = clockShown(app.landscape), brand = !app.landscape) { bodies[screen]() } }
                }
            }
        }
        val cut = ArrayList<String>()
        for ((i, name) in app.screens.keys.withIndex()) {
            screen = i
            language = Language.RU
            val russian = labels()
            assertTrue(name, russian.isNotEmpty())
            for (l in Language.entries - Language.RU) {
                language = l
                val here = labels()
                for ((n, label) in here.withIndex()) {
                    // the lists are in the order of their own alphabet, so a label is held against the one in its place only roughly
                    val was = russian.getOrNull(n)?.trouble
                    if (label.trouble != null && was == null) cut += "$name ${l.tag}: ${label.trouble} «${label.text}» (${russian.getOrNull(n)?.text})"
                }
            }
        }
        assertEquals("", cut.joinToString("\n"))
    }

    private class Label(val text: String, val trouble: String?)

    private fun labels(): List<Label> {
        repeat(3) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
        return compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes().mapNotNull(::label)
    }

    private fun label(node: SemanticsNode): Label? {
        val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: return null
        val out = ArrayList<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
        val laid = out.firstOrNull() ?: return null
        val broken = (0 until laid.lineCount - 1).any { line ->
            val end = laid.getLineEnd(line)
            end in 1 until text.length && text[end - 1].isLetter() && text[end].isLetter()
        }
        val caps = text.any { it.isLetter() } && text == text.uppercase()
        // what stands before it in the row has pushed it over the edge; a row that scrolls is meant to go on there
        val scrolls = generateSequence(node.parent) { it.parent }.any { it.config.contains(SemanticsProperties.HorizontalScrollAxisRange) }
        return Label(
            text,
            when {
                !scrolls && node.boundsInRoot.height > 0 && node.boundsInRoot.width < node.size.width - 1 -> "pushed out"
                laid.didOverflowHeight || (0 until laid.lineCount).any { laid.isLineEllipsized(it) || laid.getLineRight(it) > laid.size.width + 1 } -> "cut"
                broken -> "a word is broken"
                caps && text.length < 24 && laid.lineCount > 1 + text.count { it == '\n' } -> "in ${laid.lineCount} lines"
                else -> null
            },
        )
    }

    @Test fun `the fonts of the app have every letter of every language`() {
        val letters = "АаӘәБбВвГгҒғДдЕеЁёЖжЗзИиЙйКкҚқЛлМмНнҢңОоӨөПпРрСсТтУуҰұҮүФфХхҺһЦцЧчШшЩщЪъЫыІіЬьЭэЮюЯяЄєЇїҐґÁáÉéÍíÓóÚúÜüÑñ¿¡ÀàÂâÃãÇçÊêÔôÕõ"
        for (face in listOf(Typeface.MONOSPACE, Typeface.DEFAULT, Typeface.DEFAULT_BOLD)) {
            val paint = Paint().apply { typeface = face }
            assertEquals("", letters.filter { !paint.hasGlyph("$it") })
        }
    }

    @Test fun `every country has a name in every language`() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        for (l in Language.entries) {
            val names = AllCountries.of(app.speaking(l)).entries
            assertEquals(l.tag, COUNTRIES.size + 1, names.map { it.name }.distinct().size)
            assertTrue(l.tag, names.none { it.name.isBlank() || it.name == it.id.uppercase() })
        }
    }
}
