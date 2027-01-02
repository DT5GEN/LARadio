package app.smradio.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import app.smradio.R

/**
 * The signs of the player, drawn by the app in the colour of the theme. As letters they depend on the phone: where the
 * font has none, the system shows an orange emoji square inside the green button (D-212). [width] and [height] are in
 * parts of the letter size, as the letters had on Samsung.
 */
internal enum class PlayerIcon(val letter: Char, @StringRes val label: Int, val width: Float, val height: Float) {
    PLAY('▶', R.string.icon_play, 0.74f, 0.8f),
    PAUSE('⏸', R.string.icon_pause, 0.68f, 0.76f),
    PREVIOUS('⏮', R.string.icon_previous, 1f, 0.72f),
    NEXT('⏭', R.string.icon_next, 1f, 0.72f),
    ;

    fun DrawScope.draw(color: Color) {
        val w = size.width
        val h = size.height
        when (this@PlayerIcon) {
            // a little to the right: the weight of a triangle is at its base
            PLAY -> triangle(color, w * 0.1f, w)
            PAUSE -> {
                val bar = Size(w * 0.35f, h)
                drawRect(color, Offset.Zero, bar)
                drawRect(color, Offset(w - bar.width, 0f), bar)
            }
            PREVIOUS -> {
                drawRect(color, Offset.Zero, Size(w * BAR, h))
                triangle(color, w * (BAR + 1f) / 2, w * BAR)
                triangle(color, w, w * (BAR + 1f) / 2)
            }
            NEXT -> {
                triangle(color, 0f, w * (1f - BAR) / 2)
                triangle(color, w * (1f - BAR) / 2, w * (1f - BAR))
                drawRect(color, Offset(w * (1f - BAR), 0f), Size(w * BAR, h))
            }
        }
    }

    /** from its base at [from] to its point at [to] */
    private fun DrawScope.triangle(color: Color, from: Float, to: Float) = drawPath(
        Path().apply { moveTo(from, 0f); lineTo(to, size.height / 2); lineTo(from, size.height); close() }, color,
    )

    companion object {
        private const val BAR = 0.13f
        val letters = entries.associateBy { it.letter }
    }
}

/** The sign on a round button; [size] is the size of the letter it stands for. */
@Composable
internal fun PlayerSign(icon: PlayerIcon, color: Color, size: TextUnit, /** false: the key around it says what it is */ named: Boolean = true) {
    val name = stringResource(icon.label)
    val em = with(LocalDensity.current) { size.toDp() }
    Spacer(Modifier.size(em * icon.width, em * icon.height).then(if (named) Modifier.semantics { contentDescription = name } else Modifier).drawBehind { with(icon) { draw(color) } })
}

/** A line of text whose "▶ ⏸ ⏮ ⏭" are drawn like on the buttons; it is still read and found as the same text. */
internal class SignedLine(text: String) {
    private val icons: List<Pair<Int, PlayerIcon>> = text.mapIndexedNotNull { i, c -> PlayerIcon.letters[c]?.let { i to it } }
    val annotated: AnnotatedString = if (icons.isEmpty()) AnnotatedString(text) else buildAnnotatedString {
        for (c in text) PlayerIcon.letters[c]?.let { appendInlineContent(it.name, c.toString()) } ?: append(c)
    }

    /** for measuring the line without showing it */
    val placeholders: List<AnnotatedString.Range<Placeholder>> = icons.map { (i, icon) -> AnnotatedString.Range(room(icon), i, i + 1) }

    fun drawn(color: Color): Map<String, InlineTextContent> = icons.map { it.second }.distinct().associate { icon ->
        icon.name to InlineTextContent(room(icon)) { Spacer(Modifier.fillMaxSize().testTag(SIGN_TAG).drawBehind { with(icon) { draw(color) } }) }
    }

    private fun room(icon: PlayerIcon) = Placeholder(icon.width.em, icon.height.em, PlaceholderVerticalAlign.TextCenter)
}

internal const val SIGN_TAG = "sign"

@Composable
internal fun SignText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = TextStyle.Default,
    maxLines: Int = Int.MAX_VALUE,
    softWrap: Boolean = true,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    val line = SignedLine(text)
    val full = LocalTextStyle.current.merge(style)
    Text(line.annotated, modifier, color = color, style = full, maxLines = maxLines, softWrap = softWrap, overflow = overflow, inlineContent = line.drawn(color))
}
