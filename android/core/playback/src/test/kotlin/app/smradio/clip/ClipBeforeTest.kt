package app.smradio.clip

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/** What moves in the five looks that were there before the cars, and where, stays as it was (D-259). */
class ClipBeforeTest {
    private val bars = FloatArray(SoundMotion.BARS) { ((it * 7) % 10) / 9f }

    @Test fun `the five looks of before have the same pictures in the same places`() {
        val now = StringBuilder()
        for (theme in listOf(ClipTheme.SUNSET, ClipTheme.NIGHT, ClipTheme.PIER, ClipTheme.DISCO, ClipTheme.SNOW)) for (look in ClipLook.entries) for (words in listOf(false, true)) {
            val s = ClipScene(look, words = words, theme = theme)
            val all = listOf(s.boxX, s.boxY, s.boxScale) + s.sky + s.ground + s.before + s.ledge + s.garlands.flatMap { it.lit }.map { listOf(it.x, it.y, it.color) } + listOf(0f, 1.9f, 33.3f).flatMap { s.at(it, bars, 0.6f, nod = 0.4f, late = 0.2f) }
            // two decimals: the last digits of a sine are not the same on every computer
            val text = all.joinToString("\n").replace(Regex("""-?\d+\.\d+(E-?\d+)?""")) { "%.1f".format(Locale.ROOT, it.value.toDouble() + 0.0).replace("-0.0", "0.0") }
            now.append("$theme $look $words ${all.size} ${text.filter { it.isLetter() }.hashCode()} ${"%.0f".format(Locale.ROOT, Regex("""-?\d+\.\d""").findAll(text).sumOf { it.value.toDouble() } / 10)}\n")
        }
        System.getenv("CLIP_BEFORE")?.let { java.io.File(it, "places.txt").writeText(now.toString()); return }
        assertEquals(javaClass.getResource("/clip-before.txt")!!.readText().replace("\r", ""), now.toString())
    }
}
