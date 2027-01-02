package app.smradio.ui

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.weather.Sky
import kotlin.math.abs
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
    val canWipe by androidx.compose.runtime.rememberUpdatedState(state.canWipe)
    val open by androidx.compose.runtime.rememberUpdatedState(onOpen)
    val wipe by androidx.compose.runtime.rememberUpdatedState(onWipe)
    Row(
        Modifier.pointerInput(Unit) {
            detectTapGestures(
                onPress = {
                    val released = withTimeoutOrNull(WEATHER_HOLD_MS) { tryAwaitRelease() }
                    if (released == null) open()
                },
                // a tap: the glass mode (wipe, breathe) when the glass covers the whole screen, else just the hint
                onTap = { if (canWipe) wipe() else Toast.makeText(context, hint, Toast.LENGTH_SHORT).show() },
            )
        }.padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // the test weather shows in amber, so it is not taken for the real one
        val color = if (state.test != null) Sand else Lit
        WeatherIcon(now.sky, now.isDay, pixel = size.pixel, color = color)
        // on a display as the digits of the clock; a plus is not for segments
        val degrees = temp(now.tempC)
        val digits = degrees.removeSuffix("°").removePrefix("+")
        if (LocalSegments.current == SegmentStyle.OFF) Text(degrees, Modifier.padding(start = 5.dp), color = Sand, fontFamily = FontFamily.Monospace, fontSize = size.text, lineHeight = size.text * 1.15f, maxLines = 1, softWrap = false)
        else Row(Modifier.padding(start = 5.dp).clearAndSetSemantics { text = AnnotatedString(degrees) }) {
            SegmentNumber(digits, size.text) {}
            Text("°", color = Color(LocalSegments.current.argb), fontFamily = FontFamily.Monospace, fontSize = size.text, lineHeight = size.text)
        }
    }
}

/** How big the weather is drawn: one pixel of the picture and the temperature. */
enum class WeatherSize(val pixel: Dp, val text: TextUnit) {
    /** the display of the upright player */
    SMALL(2.4.dp, 19.sp),
    /** the display of the car screen */
    CAR(3.dp, 25.sp),
    /** the lower display on its side */
    FAR(2.2.dp, 18.sp),
    /** the same in the car, read from the driver's seat */
    CAR_SIDE(2.7.dp, 25.sp),
}

private const val WEATHER_HOLD_MS = 1500L
