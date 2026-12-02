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
import androidx.compose.ui.graphics.asImageBitmap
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
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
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

private fun temp(t: Double): String {
    val r = t.roundToInt()
    return (if (r > 0) "+" else if (r < 0) "−" else "") + kotlin.math.abs(r) + "°"
}

/**
 * The corner under "⏭": picture and temperature; hold for 1.5 s — the week ahead; a tap — wipe the glass (or a
 * hint when there is nothing on it). [big]: the car screen.
 */
@Composable
fun WeatherCorner(state: WeatherUi, onOpen: () -> Unit, onWipe: () -> Unit, big: Boolean = false) {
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
        WeatherIcon(now.sky, now.isDay, pixel = if (big) 1.8.dp else 1.1.dp, color = color)
        Text(" " + temp(now.tempC), color = color, fontFamily = FontFamily.Monospace, fontSize = if (big) 17.sp else 11.sp)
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
fun WeatherSettings(
    state: WeatherUi,
    onEnabled: (Boolean) -> Unit,
    onSearch: (String) -> Unit,
    onPick: (City) -> Unit,
    onStep: (Int) -> Unit,
    onGlass: (Boolean) -> Unit,
) {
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
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.weather_glass), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.weight(1f))
                FilterChip(stringResource(R.string.weather_glass_on), state.glassOn, Lit) { onGlass(true) }
                FilterChip(stringResource(R.string.weather_glass_off), !state.glassOn, Lit) { onGlass(false) }
            }
            Text(stringResource(R.string.weather_glass_hint), color = Muted.copy(alpha = 0.8f), fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 4.dp))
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
fun WeatherTestScreen(state: WeatherUi, onSet: (TestWeather?) -> Unit, onStyle: (app.smradio.weather.FrostStyle) -> Unit, onBack: () -> Unit) {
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
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.weather_test_style), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((st, res) in listOf(
                app.smradio.weather.FrostStyle.AUTO to R.string.weather_style_auto,
                app.smradio.weather.FrostStyle.FERN to R.string.weather_style_fern,
                app.smradio.weather.FrostStyle.STARS to R.string.weather_style_stars,
                app.smradio.weather.FrostStyle.MATTE to R.string.weather_style_matte,
            )) FilterChip(stringResource(res), state.frostStyle == st, Lit) { onStyle(st) }
        }
        Text(
            stringResource(R.string.weather_test_glass, (state.glass.frost * 100).roundToInt(), (state.glass.fog * 100).roundToInt()),
            color = Lit, fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.padding(top = 16.dp),
        )
    }
}

/** The pictures of the glass: the matte ice and fog (coarse), the crystals (half the screen resolution), their glow. */
class GlassPicture(val haze: androidx.compose.ui.graphics.ImageBitmap, val lines: androidx.compose.ui.graphics.ImageBitmap, val glow: androidx.compose.ui.graphics.ImageBitmap)

/** the colour of the ice: white with a breath of the phosphor green */
internal const val ICE = 0xFFE1FFEB.toInt()

/**
 * Draws the glass once: a coarse grid of matte ice (thick at the edges, fading smoothly) and fog, then the crystals
 * of [app.smradio.weather.FrostCrystals] as thin anti-aliased lines, then a soft copy of them (scaled down and up
 * again — a cheap blur) for the green glow of the screen shining through the ice.
 * [scale]: pixels of the picture per dp (the frost is laid out in dp, so it looks the same on any screen).
 */
fun renderGlass(w: Int, h: Int, frost: Float, fog: Float, style: app.smradio.weather.FrostStyle, scale: Float): GlassPicture {
    val wDp = w / scale
    val hDp = h / scale
    val cell = 4
    val cols = w / cell + 1
    val rows = h / cell + 1
    val px = IntArray(cols * rows)
    val drops = if (fog > 0.01f) app.smradio.weather.FogDrops.layout(wDp, hDp, fog, seed = 7) else null
    for (j in 0 until rows) for (i in 0 until cols) {
        val x = i * cell.toFloat()
        val y = j * cell.toFloat()
        val grain = ((i * 73856093) xor (j * 19349663)).let { ((it ushr 8) and 0xFFFF) / 65535f }
        val ice = app.smradio.weather.FrostCrystals.haze(x / scale, y / scale, wDp, hDp, frost, style, grain)
        // the trails of running drops are clear of the mist
        val mist = if (drops != null) app.smradio.weather.FrostPattern.alpha(x / 2f, y / 2f, w / 2f, h / 2f, 0f, fog) * (1 - drops.clearAt(x / scale, y / scale)) else 0f
        val a = (ice + mist * (1 - ice)).coerceIn(0f, app.smradio.weather.FrostPattern.MAX_ALPHA)
        px[j * cols + i] = ((a * 255).toInt() shl 24) or (ICE and 0xFFFFFF)
    }
    val haze = android.graphics.Bitmap.createBitmap(px, cols, rows, android.graphics.Bitmap.Config.ARGB_8888)
    val lines = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(lines)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = ICE
        // "this.": the function has a parameter called style too
        this.style = android.graphics.Paint.Style.STROKE
        strokeCap = android.graphics.Paint.Cap.ROUND
    }
    app.smradio.weather.FrostCrystals.generate(wDp, hDp, frost, style, seed = 7) { x0, y0, x1, y1, a, kind ->
        paint.strokeWidth = (app.smradio.weather.FrostCrystals.width(kind) * scale).coerceAtLeast(0.5f)
        paint.alpha = (a * 0.95f * 255).toInt().coerceIn(0, 235)
        canvas.drawLine(x0 * scale, y0 * scale, x1 * scale, y1 * scale, paint)
    }
    if (drops != null) drawDrops(canvas, drops, scale, fog)
    val glow = android.graphics.Bitmap.createScaledBitmap(lines, (w / 6).coerceAtLeast(1), (h / 6).coerceAtLeast(1), true)
    return GlassPicture(haze.asImageBitmap(), lines.asImageBitmap(), glow.asImageBitmap())
}

/**
 * Drops on a fogged glass: a tiny droplet is a dot; a bigger one is a little lens — faint body, brighter rim and a
 * highlight at the top left. The trails of running drops get a thin wet shine along both edges.
 */
private fun drawDrops(canvas: android.graphics.Canvas, layout: app.smradio.weather.FogDrops.Layout, scale: Float, fog: Float) {
    val fill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = ICE }
    val rim = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = ICE
        style = android.graphics.Paint.Style.STROKE
    }
    val strength = (0.6f + 0.4f * fog).coerceAtMost(1f)
    for (t in layout.trickles) {
        rim.strokeWidth = (0.35f * scale).coerceAtLeast(0.5f)
        rim.alpha = (0.28f * strength * 255).toInt()
        for (side in intArrayOf(-1, 1)) {
            val path = android.graphics.Path()
            var y = t.y0
            path.moveTo((t.xAt(y) + side * t.halfWidth(y)) * scale, y * scale)
            while (y < t.y1) {
                y = minOf(t.y1, y + 3f)
                path.lineTo((t.xAt(y) + side * t.halfWidth(y)) * scale, y * scale)
            }
            canvas.drawPath(path, rim)
        }
    }
    for (d in layout.drops) {
        val cx = d.x * scale
        val cy = d.y * scale
        val r = d.r * scale
        if (d.r < 0.8f) {
            fill.alpha = (0.4f * strength * 255).toInt()
            canvas.drawCircle(cx, cy, r.coerceAtLeast(0.5f), fill)
            continue
        }
        fill.alpha = (0.14f * strength * 255).toInt()
        canvas.drawCircle(cx, cy, r, fill)
        rim.strokeWidth = (r * 0.18f).coerceAtLeast(0.5f)
        rim.alpha = (0.45f * strength * 255).toInt()
        canvas.drawCircle(cx, cy, r, rim)
        fill.alpha = (0.9f * strength * 255).toInt()
        canvas.drawCircle(cx - r * 0.38f, cy - r * 0.38f, r * 0.28f, fill)
    }
}
