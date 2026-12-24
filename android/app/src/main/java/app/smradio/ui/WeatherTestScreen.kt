package app.smradio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.weather.TestFall
import app.smradio.weather.TestWeather
import kotlin.math.roundToInt

/** Hidden: a hand-set weather for the glass (temperature, humidity, fog, rain and snow), to see it without waiting for frost. */
@Composable
fun WeatherTestScreen(state: WeatherUi, onSet: (TestWeather?) -> Unit, onStyle: (app.smradio.weather.FrostStyle) -> Unit, onBack: () -> Unit) {
    val t = state.test ?: TestWeather(-10.0, 90, false)
    val on = state.test != null
    HeadedScreen(stringResource(R.string.weather_test_title), onBack, Modifier.background(Bg)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            ScrolledTitle(stringResource(R.string.weather_test_title))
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
            Text(stringResource(R.string.weather_test_fall), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((f, res) in listOf(
                    TestFall.NONE to R.string.weather_fall_none,
                    TestFall.DRIZZLE to R.string.weather_fall_drizzle,
                    TestFall.RAIN to R.string.weather_fall_rain,
                    TestFall.STORM to R.string.weather_fall_storm,
                    TestFall.SNOW to R.string.weather_fall_snow,
                    TestFall.SLEET to R.string.weather_fall_sleet,
                )) FilterChip(stringResource(res), t.fall == f, Lit) { onSet(t.copy(fall = f)) }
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
}
