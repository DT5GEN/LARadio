package app.smradio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.weather.WeatherCodes
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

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
