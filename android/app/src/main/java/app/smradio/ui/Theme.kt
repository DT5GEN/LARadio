package app.smradio.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

// CRT-monitor skin: phosphor green on near-black, amber accents, white-hot peaks.
val Bg = Color(0xFF020904)
val Panel = Color(0xFF06140A)
val Panel2 = Color(0xFF0A1D10)
val TextMain = Color(0xFFC8FFD4)   // pale phosphor
val Muted = Color(0xFF5FBF7A)      // dim phosphor
val Line = Color(0xFF14401F)
val Sand = Color(0xFFFFB000)       // amber
val Lit = Color(0xFF39FF6A)        // bright phosphor
val Dim = Color(0xFF0F4A22)
val Hot = Color(0xFFFFE066)        // hot yellow
val ErrorRed = Color(0xFFFF5A4D)

fun parseColor(hex: String, fallback: Color = Lit): Color = try {
    Color(android.graphics.Color.parseColor(hex))
} catch (e: IllegalArgumentException) {
    fallback
}

/** Screen effects. Turned off in Car mode (nothing should distract the driver) and via the setting. */
object CrtFx {
    var scanlines by mutableStateOf(true)
}

@Composable
fun RetroTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Bg,
            surface = Panel,
            onBackground = TextMain,
            onSurface = TextMain,
            primary = Lit,
            onPrimary = Bg,
        ),
    ) {
        // terminal font + soft phosphor glow for every text that does not set its own font
        ProvideTextStyle(
            TextStyle(
                fontFamily = FontFamily.Monospace,
                shadow = if (CrtFx.scanlines) Shadow(Lit.copy(alpha = 0.45f), Offset.Zero, 7f) else null,
            )
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        drawContent()
                        if (CrtFx.scanlines) {
                            val step = 3.dp.toPx()
                            val h = 1.dp.toPx()
                            var y = 0f
                            while (y < size.height) {
                                drawRect(Color.Black.copy(alpha = 0.16f), Offset(0f, y), Size(size.width, h))
                                y += step
                            }
                            // darker corners, like the edge of a tube
                            drawRect(
                                Brush.radialGradient(
                                    0.55f to Color.Transparent,
                                    1f to Color.Black.copy(alpha = 0.38f),
                                    center = center,
                                    radius = maxOf(size.width, size.height) * 0.75f,
                                )
                            )
                        }
                    }
            ) { content() }
        }
    }
}
