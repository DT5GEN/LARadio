package app.smradio.ui

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.text.asString
import app.smradio.weather.City
import app.smradio.weather.Sky
import app.smradio.weather.TestWeather
import app.smradio.weather.WeatherCodes
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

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

private fun temp(t: Double): String {
    val r = t.roundToInt()
    return (if (r > 0) "+" else if (r < 0) "−" else "") + kotlin.math.abs(r) + "°"
}

/** The corner under "⏭": picture and temperature; hold for 1.5 s — the week ahead. A tap says so. */
@Composable
fun WeatherCorner(state: WeatherUi, onOpen: () -> Unit) {
    val w = state.weather ?: return
    val context = LocalContext.current
    val hint = stringResource(R.string.weather_hold_hint)
    Row(
        Modifier.pointerInput(Unit) {
            detectTapGestures(
                onPress = {
                    val released = withTimeoutOrNull(WEATHER_HOLD_MS) { tryAwaitRelease() }
                    if (released == null) onOpen()
                },
                onTap = { Toast.makeText(context, hint, Toast.LENGTH_SHORT).show() },
            )
        }.padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeatherIcon(w.now.sky, w.now.isDay, pixel = 1.1.dp)
        Text(" " + temp(w.now.tempC), color = Lit, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
    }
}

private const val WEATHER_HOLD_MS = 1500L

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = TextMain, unfocusedTextColor = TextMain,
    focusedBorderColor = Lit, unfocusedBorderColor = Line,
    focusedLabelColor = Lit, unfocusedLabelColor = Muted, cursorColor = Lit,
)

/** The "WEATHER" section of the settings: on/off, the city (search), how often to update. */
@Composable
fun WeatherSettings(state: WeatherUi, onEnabled: (Boolean) -> Unit, onSearch: (String) -> Unit, onPick: (City) -> Unit, onStep: (Int) -> Unit) {
    var query by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(stringResource(R.string.weather_on), state.enabled, Lit) { onEnabled(true) }
            FilterChip(stringResource(R.string.weather_off), !state.enabled, Lit) { onEnabled(false) }
        }
        Text(stringResource(R.string.weather_hint), color = Muted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
        if (state.enabled) {
            Text(
                stringResource(R.string.weather_city, listOf(state.city.name, state.city.country).filter { it.isNotBlank() }.joinToString(", ")),
                color = TextMain, fontFamily = FontFamily.Monospace, fontSize = 13.sp,
            )
            state.weather?.let { w ->
                Text(
                    stringResource(R.string.weather_now, temp(w.now.tempC), w.now.humidity),
                    color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                )
            }
            state.error?.let { Text(it.asString(), color = ErrorRed, fontFamily = FontFamily.Monospace, fontSize = 12.sp) }
            OutlinedTextField(
                query, { query = it; onSearch(it) }, label = { Text(stringResource(R.string.weather_search)) }, singleLine = true,
                colors = fieldColors(), modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            for (c in state.results) {
                Text(
                    listOf(c.name, c.country).filter { it.isNotBlank() }.joinToString(", "), color = Sand, fontFamily = FontFamily.Monospace, fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth().clickable { query = ""; onPick(c) }.padding(vertical = 8.dp),
                )
            }
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.weather_interval_label), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.weight(1f))
                FilterChip("−5", false, Sand) { onStep(-5) }
                Text(
                    stringResource(R.string.weather_interval, state.intervalMin), color = TextMain, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 10.dp),
                )
                FilterChip("+5", false, Sand) { onStep(5) }
            }
        }
    }
}

/** The week ahead: per day night, morning, day and evening — picture, temperature, chance of rain or snow. */
@Composable
fun ForecastScreen(state: WeatherUi, onBack: () -> Unit) {
    val parts = listOf(R.string.weather_night, R.string.weather_morning, R.string.weather_day, R.string.weather_evening).map { stringResource(it) }
    Column(Modifier.fillMaxSize().background(Bg).topInset().padding(horizontal = 16.dp)) {
        Text(
            stringResource(R.string.back), color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth().clickable(onClick = onBack).padding(vertical = 12.dp, horizontal = 4.dp),
        )
        Text(stringResource(R.string.weather_forecast_title), color = TextMain, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Text(state.city.name, color = Sand, fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.padding(bottom = 10.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            for (d in state.weather?.days.orEmpty()) {
                val date = runCatching { LocalDate.parse(d.date) }.getOrNull()
                val title = date?.let {
                    it.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).uppercase() + " " + String.format(Locale.US, "%02d.%02d", it.dayOfMonth, it.monthValue)
                } ?: d.date
                Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(12.dp)).background(Panel2).padding(12.dp)) {
                    Text(title, color = TextMain, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth()) {
                        for ((i, p) in d.parts.withIndex()) {
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(parts[i], color = Muted, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                                if (p == null) {
                                    Text("—", color = Muted, fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
                                } else {
                                    WeatherIcon(WeatherCodes.sky(p.code), day = i in 1..2, modifier = Modifier.padding(vertical = 4.dp), pixel = 1.6.dp)
                                    Text(temp(p.tempC), color = TextMain, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                                    if (p.rainChance > 0) Text("${p.rainChance}%", color = Sand, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }
            }
            Text(stringResource(R.string.weather_source), color = Muted.copy(alpha = 0.7f), fontFamily = FontFamily.Monospace, fontSize = 10.sp, modifier = Modifier.padding(vertical = 10.dp))
        }
    }
}

/** Hidden: a hand-set weather for the glass (temperature, humidity, fog), to see it without waiting for frost. */
@Composable
fun WeatherTestScreen(state: WeatherUi, onSet: (TestWeather?) -> Unit, onBack: () -> Unit) {
    val t = state.test ?: TestWeather(-10.0, 90, false)
    val on = state.test != null
    Column(Modifier.fillMaxSize().background(Bg).topInset().padding(horizontal = 16.dp)) {
        Text(
            stringResource(R.string.back), color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth().clickable(onClick = onBack).padding(vertical = 12.dp, horizontal = 4.dp),
        )
        Text(stringResource(R.string.weather_test_title), color = TextMain, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Text(stringResource(R.string.weather_test_intro), color = Muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp, bottom = 14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(stringResource(R.string.weather_test_on), on, Lit) { onSet(t) }
            FilterChip(stringResource(R.string.weather_test_off), !on, Lit) { onSet(null) }
        }
        Spacer(Modifier.height(16.dp))
        @Composable
        fun stepper(label: String, value: String, steps: List<Pair<String, () -> Unit>>) {
            Text(label, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.padding(top = 6.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                for ((s, act) in steps.take(2)) FilterChip(s, false, Sand, act)
                Text(value, color = TextMain, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.width(72.dp).padding(horizontal = 6.dp))
                for ((s, act) in steps.drop(2)) FilterChip(s, false, Sand, act)
            }
        }
        stepper(stringResource(R.string.weather_test_temp), temp(t.tempC), listOf(
            "−5" to { onSet(t.copy(tempC = (t.tempC - 5).coerceAtLeast(-30.0))) },
            "−1" to { onSet(t.copy(tempC = (t.tempC - 1).coerceAtLeast(-30.0))) },
            "+1" to { onSet(t.copy(tempC = (t.tempC + 1).coerceAtMost(35.0))) },
            "+5" to { onSet(t.copy(tempC = (t.tempC + 5).coerceAtMost(35.0))) },
        ))
        stepper(stringResource(R.string.weather_test_humidity), "${t.humidity}%", listOf(
            "−10" to { onSet(t.copy(humidity = (t.humidity - 10).coerceAtLeast(0))) },
            "−1" to { onSet(t.copy(humidity = (t.humidity - 1).coerceAtLeast(0))) },
            "+1" to { onSet(t.copy(humidity = (t.humidity + 1).coerceAtMost(100))) },
            "+10" to { onSet(t.copy(humidity = (t.humidity + 10).coerceAtMost(100))) },
        ))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(stringResource(R.string.weather_test_fog), t.fog, Lit) { onSet(t.copy(fog = !t.fog)) }
        }
        Text(
            stringResource(R.string.weather_test_glass, (state.glass.frost * 100).roundToInt(), (state.glass.fog * 100).roundToInt()),
            color = Lit, fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.padding(top = 16.dp),
        )
    }
}
