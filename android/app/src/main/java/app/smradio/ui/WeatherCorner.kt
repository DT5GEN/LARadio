package app.smradio.ui

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.times
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.weather.Sky
import kotlin.math.roundToInt
import kotlinx.coroutines.withTimeoutOrNull

/** 11×11 pixel pictures in the style of an electronic clock's weather display. */
private val PICTURES: Map<String, List<String>> = run {
    val cloudUp = listOf(
        "    ###    ",
        "  ### ###  ",
        " ##     ## ",
        "##       ##",
        "#         #",
        "###########",
    )
    fun withBelow(vararg rows: String) = cloudUp + rows.toList()
    mapOf(
        "sun" to listOf(
            "     #     ", "  #     #  ", "    ###    ", "   #####   ", "  #######  ", "# ####### #",
            "  #######  ", "   #####   ", "    ###    ", "  #     #  ", "     #     ",
        ),
        "moon" to listOf(
            "    ####   ", "   ##      ", "  ##       ", " ##        ", " ##        ", " ##        ",
            " ##        ", "  ##       ", "   ##      ", "    ####   ", "           ",
        ),
        "cloud" to listOf("           ", "           ", "           ") + cloudUp + listOf("           ", "           "),
        "partly" to listOf(
            "  #        ", "#  ###     ", "  #####    ", " ######### ", "  ##    ## ", " ##      ##",
            "##        #", "#         #", "###########", "           ", "           ",
        ),
        "partlyNight" to listOf(
            " ##        ", "##         ", "##  ###    ", "## ##  ### ", " ###     ##", " ##       #",
            "##        #", "#         #", "###########", "           ", "           ",
        ),
        "fog" to listOf(
            "           ", "           ", "###########", "           ", " ######### ", "           ",
            "###########", "           ", " ######### ", "           ", "           ",
        ),
        "drizzle" to withBelow("           ", "  #     #  ", "           ", "     #     ", "           "),
        "rain" to withBelow("           ", " #  #  #   ", "#  #  #    ", "           ", " #  #  #   "),
        "sleet" to withBelow("           ", " #    #    ", "#    ###   ", "      #  # ", "        #  "),
        "snow" to withBelow("           ", " #     #   ", "###   ###  ", " #     #   ", "           "),
        "storm" to withBelow("     ##    ", "    ##     ", "   ####    ", "     #     ", "    #      "),
    )
}

private fun pictureOf(sky: Sky, day: Boolean) = PICTURES.getValue(
    when (sky) {
        Sky.CLEAR -> if (day) "sun" else "moon"
        Sky.PARTLY -> if (day) "partly" else "partlyNight"
        Sky.CLOUDY -> "cloud"
        Sky.FOG -> "fog"
        Sky.DRIZZLE -> "drizzle"
        Sky.RAIN -> "rain"
        Sky.SLEET -> "sleet"
        Sky.SNOW -> "snow"
        Sky.STORM -> "storm"
    },
)

/** The weather picture, drawn square pixel by square pixel in the phosphor green of the text. */
@Composable
fun WeatherIcon(sky: Sky, day: Boolean, modifier: Modifier = Modifier, pixel: Dp = 1.3.dp, color: Color = Lit) {
    val rows = pictureOf(sky, day)
    Canvas(modifier.size(pixel * 11)) {
        val p = pixel.toPx()
        for ((y, row) in rows.withIndex()) for ((x, ch) in row.withIndex()) {
            if (ch == '#') drawRect(color, Offset(x * p, y * p), Size(p * 0.9f, p * 0.9f))
        }
    }
}

internal fun temp(t: Double): String {
    val r = t.roundToInt()
    return (if (r > 0) "+" else if (r < 0) "−" else "") + kotlin.math.abs(r) + "°"
}

/**
 * The corner under "⏭": picture and temperature; hold for 1.5 s — the week ahead; a tap — wipe the glass (or a
 * hint when there is nothing on it).
 */
@Composable
fun WeatherCorner(state: WeatherUi, onOpen: () -> Unit, onWipe: () -> Unit, size: WeatherSize = WeatherSize.SMALL) {
    val now = state.shown ?: return
    val context = LocalContext.current
    val hint = stringResource(R.string.weather_hold_hint)
    // the gesture handler lives across recompositions: read the latest weather, not the first one
    val canWipe by androidx.compose.runtime.rememberUpdatedState(state.glassShown)
    val open by androidx.compose.runtime.rememberUpdatedState(onOpen)
    val wipe by androidx.compose.runtime.rememberUpdatedState(onWipe)
    Row(
        Modifier.pointerInput(Unit) {
            detectTapGestures(
                onPress = {
                    val released = withTimeoutOrNull(WEATHER_HOLD_MS) { tryAwaitRelease() }
                    if (released == null) open()
                },
                // a tap: the glass mode (wipe, breathe) when the glass layer is on, else just the hint
                onTap = { if (canWipe) wipe() else Toast.makeText(context, hint, Toast.LENGTH_SHORT).show() },
            )
        }.padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // the test weather shows in amber, so it is not taken for the real one
        val color = if (state.test != null) Sand else Lit
        WeatherIcon(now.sky, now.isDay, pixel = size.pixel, color = color)
        Text(" " + temp(now.tempC), color = color, fontFamily = FontFamily.Monospace, fontSize = size.text, lineHeight = size.text * 1.15f)
    }
}

/** How big the weather is drawn: one pixel of the picture and the temperature. */
enum class WeatherSize(val pixel: Dp, val text: TextUnit) {
    /** the corner of the portrait panel */
    SMALL(1.1.dp, 11.sp),
    /** the car screen, and under the big clock in landscape */
    CAR(1.8.dp, 17.sp),
    /** the status line in landscape, read from the driver's seat */
    FAR(2.5.dp, 25.sp),
}

private const val WEATHER_HOLD_MS = 1500L
