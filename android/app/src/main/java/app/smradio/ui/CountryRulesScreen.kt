package app.smradio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.data.COUNTRIES
import app.smradio.data.flagOf

private class RuleEntry(val id: String, val name: String, val flag: String)

/**
 * "Правила для стран": a shield with a padlock per country. A lit shield means that every request for stations of that
 * country goes only through the VPN profiles: direct is never tried, whatever the mode on the routing screen says.
 */
@Composable
fun CountryRulesScreen(
    locked: Set<String>,
    tabs: List<String>,
    profilesCount: Int,
    onToggle: (String, Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val all = androidx.compose.runtime.remember {
        listOf(RuleEntry("la", "Лос-Анджелес", "")) + COUNTRIES.map { RuleEntry(it.code.lowercase(), it.nameRu, flagOf(it.code)) }
    }
    // locked first, then the countries of the tabs, then the rest
    val sorted = all.sortedWith(compareBy({ if (it.id in locked) 0 else if (it.id in tabs) 1 else 2 }, { all.indexOf(it) }))
    Column(Modifier.fillMaxSize().topInset().padding(horizontal = 16.dp)) {
        Text(
            "‹ Назад", color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth().clickable(onClick = onBack).padding(vertical = 12.dp, horizontal = 4.dp),
        )
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text("Правила для стран", color = TextMain, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "Горящий щит с замком: все станции этой страны открываются ТОЛЬКО через VPN-профили. Напрямую приложение " +
                        "даже не пытается, какой бы режим ни стоял в «Маршрутизации». Если профилей нет или они не отвечают, станция не играет.",
                    color = Muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp, bottom = 6.dp),
                )
                if (profilesCount == 0) {
                    Text(
                        "Профилей VPN пока нет — станции стран с замком не будут играть. Добавьте профили: «Настройки» → семь нажатий на строку версии.",
                        color = ErrorRed, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
            }
            items(sorted, key = { it.id }) { e ->
                val on = e.id in locked
                val shape = RoundedCornerShape(12.dp)
                Row(
                    Modifier.fillMaxWidth().clip(shape).background(Panel2)
                        .border(BorderStroke(1.dp, if (on) Lit else Line), shape)
                        .clickable { onToggle(e.id, !on) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (e.id == "la") CaliforniaFlag() else Text(e.flag, fontSize = 16.sp)
                    Text(
                        e.name, color = if (on) Lit else TextMain, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1,
                        modifier = Modifier.weight(1f).padding(start = 10.dp),
                    )
                    ShieldLock(on, Modifier.size(30.dp))
                }
            }
            item { androidx.compose.foundation.layout.Spacer(Modifier.padding(bottom = 16.dp)) }
        }
    }
}

/** Shield with a padlock; lit (glowing phosphor green) when [on], dim outline otherwise. */
@Composable
fun ShieldLock(on: Boolean, modifier: Modifier = Modifier.size(30.dp)) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val c = if (on) Lit else Muted.copy(alpha = 0.55f)
        val shield = Path().apply {
            moveTo(w * 0.5f, h * 0.04f)
            lineTo(w * 0.9f, h * 0.18f)
            lineTo(w * 0.9f, h * 0.50f)
            cubicTo(w * 0.9f, h * 0.75f, w * 0.7f, h * 0.88f, w * 0.5f, h * 0.96f)
            cubicTo(w * 0.3f, h * 0.88f, w * 0.1f, h * 0.75f, w * 0.1f, h * 0.50f)
            lineTo(w * 0.1f, h * 0.18f)
            close()
        }
        if (on) {
            drawPath(shield, Lit.copy(alpha = 0.16f))
            drawPath(shield, Lit.copy(alpha = 0.28f), style = Stroke(width = 6.dp.toPx()))
        }
        drawPath(shield, c, style = Stroke(width = 1.8.dp.toPx()))
        // padlock: body and shackle
        val bodyTop = h * 0.47f
        drawRoundRect(c, Offset(w * 0.34f, bodyTop), Size(w * 0.32f, h * 0.24f), CornerRadius(2.dp.toPx()), style = if (on) androidx.compose.ui.graphics.drawscope.Fill else Stroke(width = 1.5.dp.toPx()))
        val sw = 1.6.dp.toPx()
        drawArc(c, 180f, 180f, false, Offset(w * 0.40f, h * 0.30f), Size(w * 0.20f, h * 0.20f), style = Stroke(width = sw, cap = StrokeCap.Round))
        drawLine(c, Offset(w * 0.40f, h * 0.40f), Offset(w * 0.40f, bodyTop), strokeWidth = sw)
        drawLine(c, Offset(w * 0.60f, h * 0.40f), Offset(w * 0.60f, bodyTop), strokeWidth = sw)
    }
}
