package app.smradio.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/* Controls of the lyrics page: the meaning/analysis buttons, chips, the shift buttons, notes, languages. */

internal enum class Gem { IDLE, BUSY, READY, FAILED }

/** the glow of a ready "meaning of the song" */
internal val Ruby = Color(0xFFFF4F7B)

/**
 * "The meaning" / "the analysis": the gem in front tells the state — it turns and bounces while the request runs in
 * the background, glows (ruby / green) when the answer is ready, is red when it failed, plain amber otherwise.
 */
@Composable
internal fun NoteButton(text: String, gem: Gem, glow: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    var turn = 0f
    var scale = 1f
    if (gem == Gem.BUSY) {
        val t = rememberInfiniteTransition(label = "gem")
        turn = t.animateFloat(0f, 360f, infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing)), label = "gem-turn").value
        scale = t.animateFloat(1f, 1.3f, infiniteRepeatable(tween(750), RepeatMode.Reverse), label = "gem-bounce").value
    }
    val color = when (gem) {
        Gem.READY -> glow
        Gem.FAILED -> ErrorRed
        else -> Hot
    }
    Row(
        Modifier.clip(shape).border(BorderStroke(1.dp, color.copy(alpha = if (gem == Gem.READY) 0.9f else 0.5f)), shape)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "✦", color = color, fontSize = 15.sp,
            style = if (gem == Gem.READY) TextStyle(shadow = Shadow(glow, Offset.Zero, 18f)) else TextStyle.Default,
            modifier = Modifier.graphicsLayer { rotationZ = turn; scaleX = scale; scaleY = scale },
        )
        Text(" $text", color = Hot, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
    }
}

/** A control under the text: all the same low height (caps text plus a few pixels), lit when on. */
@Composable
internal fun ControlChip(text: String, on: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    SignText(
        text, color = if (on) Bg else Sand, style = CHIP_STYLE, maxLines = 1, overflow = TextOverflow.Clip,
        modifier = modifier
            .clip(shape)
            .background(if (on) Sand else Bg)
            .border(BorderStroke(1.dp, Sand.copy(alpha = if (on) 1f else 0.5f)), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = CHIP_SIDE, vertical = 4.dp)
            .wrapContentHeight(),
    )
}

private val CHIP_STYLE = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp, textAlign = TextAlign.Center)
private val CHIP_SIDE = 4.dp

/** The label of a chip: [full] ("⧉ КОПИЯ"), without the sign ([word]), or the [sign] alone. */
internal class ChipLabel(val full: String, val word: String = full, val sign: String = word)

/**
 * What to write on [labels] standing in equal cells [cell] wide, so that no word is cut: all with their signs, or none
 * with them, and the words that are still too long give way to their signs.
 */
@Composable
internal fun fitChips(labels: List<ChipLabel>, cell: Dp): List<String> {
    val measurer = rememberTextMeasurer()
    val style = LocalTextStyle.current.merge(CHIP_STYLE)
    val room = with(LocalDensity.current) { (cell - CHIP_SIDE * 2).toPx() }
    fun fits(text: String): Boolean {
        val line = SignedLine(text)
        return measurer.measure(line.annotated, style, softWrap = false, maxLines = 1, placeholders = line.placeholders).size.width <= room
    }
    if (labels.all { fits(it.full) }) return labels.map { it.full }
    return labels.map { if (fits(it.word)) it.word else it.sign }
}

@Composable
internal fun LanguageChip(language: String, onLanguage: (String) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        // short on the button ("РУС ▾"), the full names in the list
        ControlChip((SHORT[language] ?: language.uppercase()) + " ▾", modifier = Modifier.fillMaxWidth().fillMaxHeight()) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = Panel) {
            for ((code, name) in LANGUAGES) {
                DropdownMenuItem(
                    text = { Text(name, color = if (code == language) Sand else TextMain) },
                    onClick = { open = false; if (code != language) onLanguage(code) },
                )
            }
        }
    }
}

internal val SHORT = mapOf(
    "ru" to "РУС", "en" to "ENG", "uk" to "УКР", "es" to "ESP", "de" to "DEU", "fr" to "FRA", "it" to "ITA",
    "pt" to "POR", "pl" to "POL", "tr" to "TUR", "zh" to "中文", "ja" to "日本", "ko" to "한국",
)

/** Languages offered for translation (ML Kit codes); names in their own language. */
internal val LANGUAGES = listOf(
    "ru" to "Русский", "en" to "English", "uk" to "Українська", "es" to "Español", "de" to "Deutsch", "fr" to "Français",
    "it" to "Italiano", "pt" to "Português", "pl" to "Polski", "tr" to "Türkçe", "zh" to "中文", "ja" to "日本語", "ko" to "한국어",
)

/** The whole text for the clipboard: "Artist — Title", then the lines (or the plain text). */
internal fun lyricsText(song: app.smradio.lyrics.Song?, l: app.smradio.lyrics.Lyrics): String {
    val body = if (l.lines.isNotEmpty()) l.lines.joinToString("\n") { it.text } else l.plain.orEmpty()
    return listOfNotNull(song?.let { "${it.artist} — ${it.title}" }, body).joinToString("\n\n")
}

/** One step of the timing shift: compact, so four fit beside the value on a phone. */
@Composable
internal fun ShiftButton(text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Text(
        text, color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp,
        modifier = Modifier
            .clip(shape)
            .border(BorderStroke(1.dp, Sand.copy(alpha = 0.5f)), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
    )
}

@Composable
internal fun Note(text: String) {
    Text(text, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(bottom = 8.dp))
}
