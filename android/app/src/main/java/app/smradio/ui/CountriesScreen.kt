package app.smradio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.data.COUNTRIES
import app.smradio.data.flagOf

private data class Entry(val id: String, val flag: String, val name: String)

private val ENTRIES: List<Entry> =
    listOf(Entry("la", "🇺🇸", "Лос-Анджелес (подборка)")) +
        COUNTRIES.map { Entry(it.code.lowercase(), flagOf(it.code), it.nameRu) }

private fun ago(ms: Long): String {
    val min = (System.currentTimeMillis() - ms) / 60_000
    return when {
        min < 1 -> "только что"
        min < 60 -> "$min мин назад"
        min < 48 * 60 -> "${min / 60} ч назад"
        else -> "${min / (24 * 60)} дн назад"
    }
}

/**
 * Pick up to 3 countries: they become the tabs of the main screen. Each country's stations come from the
 * Radio Browser database and are refreshed by hand here and automatically once a day.
 */
@Composable
fun CountriesScreen(
    selected: List<String>,
    info: Map<String, Pair<Long, Int>>,
    state: Map<String, CountrySyncState>,
    landscape: Boolean,
    onBack: () -> Unit,
    onToggle: (String) -> Unit,
    onSync: (String) -> Unit,
    onSyncAll: () -> Unit,
) {
    val chosen = selected.mapNotNull { id -> ENTRIES.find { it.id == id } }
    val others = ENTRIES.filter { it.id !in selected }
    Column(Modifier.fillMaxSize().background(Bg)) {
        if (!landscape) {
            Text(
                "‹ НАЗАД", color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier
                    .topInset()
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onBack)
                    .padding(horizontal = 10.dp, vertical = 12.dp),
            )
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Страны", color = TextMain, fontSize = if (landscape) 22.sp else 28.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            FilterChip("↻ ОБНОВИТЬ ВСЕ", false, Sand, onSyncAll)
        }
        Text(
            "Выбери до 3 стран: они появятся вкладками на главном экране. Станции берутся из базы Radio Browser и обновляются раз в сутки; кнопка «ОБНОВИТЬ» заменяет нерабочие ссылки на актуальные.",
            color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item { Text("ВЫБРАНО ${chosen.size}/3", color = Muted, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)) }
            items(chosen, key = { "c-" + it.id }) { e ->
                val st = state[e.id]
                val i = info[e.id]
                val sub = when {
                    e.id == "la" -> "готовая подборка, обновляется вместе с каталогом"
                    st?.busy == true -> "обновляю…"
                    !st?.error.isNullOrEmpty() -> st?.error ?: ""
                    i != null -> "${i.second} ст. · ${ago(i.first)}"
                    else -> "ещё не загружено"
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel2).padding(start = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).clickable { onToggle(e.id) }.padding(vertical = 10.dp)) {
                        Text("✓ ${e.flag} ${e.name}", color = Lit, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(sub, color = if (st?.error != null) ErrorRed else Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (e.id != "la") {
                        FilterChip(if (st?.busy == true) "…" else "ОБНОВИТЬ", false, Sand) { if (st?.busy != true) onSync(e.id) }
                        androidx.compose.foundation.layout.Spacer(Modifier.padding(end = 8.dp))
                    }
                }
            }
            item { Text("ВСЕ СТРАНЫ", color = Muted, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp)) }
            items(others, key = { "o-" + it.id }) { e ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel)
                        .clickable { onToggle(e.id) }.padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${e.flag} ${e.name}", color = TextMain, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (selected.size >= 3) "" else "＋", color = Lit, fontSize = 18.sp)
                }
            }
        }
    }
}
