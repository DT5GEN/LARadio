package app.smradio.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.text.asString
import app.smradio.weather.City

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
    val query = remember { TextFieldState() }
    OnTyped(query, onSearch)
    Column(Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(stringResource(R.string.weather_on), state.enabled, Lit) { onEnabled(true) }
            FilterChip(stringResource(R.string.weather_off), !state.enabled, Lit) { onEnabled(false) }
        }
        SignText(stringResource(R.string.weather_hint), color = Muted, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp), modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
        if (state.enabled) {
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.weather_glass), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.weight(1f))
                FilterChip(stringResource(R.string.weather_glass_on), state.glassOn, Lit) { onGlass(true) }
                FilterChip(stringResource(R.string.weather_glass_off), !state.glassOn, Lit) { onGlass(false) }
            }
            Text(stringResource(R.string.weather_glass_hint), color = Muted.copy(alpha = 0.8f), fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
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
            RetroField(query, stringResource(R.string.weather_search), Modifier.fillMaxWidth().padding(top = 8.dp))
            for (c in state.results) {
                Text(
                    listOf(c.name, c.country).filter { it.isNotBlank() }.joinToString(", "), color = Sand, fontFamily = FontFamily.Monospace, fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth().clickable { query.clearText(); onPick(c) }.padding(vertical = 8.dp),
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
