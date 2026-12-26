package app.smradio.ui

import android.graphics.Paint
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em

/** The hearts of what is liked: [RED], the letter as the phone shows it, or [THEME], drawn in the colour of the interface. */
enum class HeartLook {
    RED, THEME;

    companion object {
        fun of(name: String?): HeartLook = entries.firstOrNull { it.name == name } ?: RED
    }
}

internal val LocalHearts = compositionLocalOf { HeartLook.RED }

/** ♥ or ♡. The drawn one stands in the place of the letter, which stays there unseen: the same room, read and found the same. */
@Composable
internal fun Heart(on: Boolean, size: TextUnit, red: Color, empty: Color, modifier: Modifier = Modifier) {
    if (!on || LocalHearts.current == HeartLook.RED) return Text(if (on) "♥" else "♡", color = if (on) red else empty, fontSize = size, modifier = modifier)
    val color = Lit
    val glows = CrtFx.level >= 1
    Text(
        "♥", color = Color.Transparent, fontSize = size, style = LocalTextStyle.current.copy(shadow = null),
        modifier = modifier.testTag(HEART_TAG).drawBehind {
            val em = size.toPx()
            val heart = Size(em * WIDE, em * HIGH)
            translate((this.size.width - heart.width) / 2 - em * LEFT, (this.size.height - heart.height) / 2) { heart(heart, color, glows) }
        },
    )
}

/** [text] after the mark of a liked one. */
@Composable
internal fun LikedText(liked: Boolean, text: String, color: Color, style: TextStyle, modifier: Modifier = Modifier) {
    val drawn = liked && LocalHearts.current == HeartLook.THEME
    val lit = Lit
    val glows = CrtFx.level >= 1
    Text(
        buildAnnotatedString {
            if (drawn) appendInlineContent(HEART_TAG, "♥") else if (liked) append("♥")
            if (liked) append(" ")
            append(text)
        },
        color = color, style = LocalTextStyle.current.merge(style), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier,
        inlineContent = if (!drawn) emptyMap() else mapOf(
            HEART_TAG to InlineTextContent(Placeholder(WIDE.em, HIGH.em, PlaceholderVerticalAlign.TextCenter)) {
                Spacer(Modifier.fillMaxSize().testTag(HEART_TAG).drawBehind { heart(size, lit, glows) })
            },
        ),
    )
}

/** The outline of the red one of Samsung, with the glow of the letters around it. */
private fun DrawScope.heart(room: Size, color: Color, glows: Boolean) {
    val w = room.width
    val h = room.height
    val path = Path().apply {
        moveTo(w * 0.5f, h * 0.15f)
        cubicTo(w * 0.44f, h * 0.05f, w * 0.35f, 0f, w * 0.26f, 0f)
        cubicTo(w * 0.1f, 0f, 0f, h * 0.12f, 0f, h * 0.28f)
        cubicTo(0f, h * 0.42f, w * 0.07f, h * 0.51f, w * 0.16f, h * 0.61f)
        lineTo(w * 0.5f, h)
        lineTo(w * 0.84f, h * 0.61f)
        cubicTo(w * 0.93f, h * 0.51f, w, h * 0.42f, w, h * 0.28f)
        cubicTo(w, h * 0.12f, w * 0.9f, 0f, w * 0.74f, 0f)
        cubicTo(w * 0.65f, 0f, w * 0.56f, h * 0.05f, w * 0.5f, h * 0.15f)
        close()
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).also { it.color = color.toArgb() }
    if (glows) paint.setShadowLayer(7f, 0f, 0f, color.copy(alpha = 0.45f).toArgb())
    drawIntoCanvas { it.nativeCanvas.drawPath(path.asAndroidPath(), paint) }
}

internal const val HEART_TAG = "heart"

/** in parts of the letter size, as the red one is on Samsung */
private const val WIDE = 1.1f
private const val HIGH = 1.07f
private const val LEFT = 0.045f
