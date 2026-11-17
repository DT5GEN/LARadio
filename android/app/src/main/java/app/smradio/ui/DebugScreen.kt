package app.smradio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.data.ScanState
import app.smradio.debug.DebugLog
import kotlinx.coroutines.delay

@Composable
private fun rememberLogEntries(n: Int, onlyProblems: Boolean): List<DebugLog.Entry> {
    var list by remember { mutableStateOf(DebugLog.recent(n, onlyProblems)) }
    LaunchedEffect(n, onlyProblems) {
        var last = -1L
        while (true) {
            val v = DebugLog.version.value
            if (v != last) { last = v; list = DebugLog.recent(n, onlyProblems) }
            delay(500)
        }
    }
    return list
}

/** Green = normal, amber = warning, bright amber + bold = error. */
@Composable
private fun LogLine(e: DebugLog.Entry, size: Int, lines: Int) {
    val color = when (e.level) {
        DebugLog.Level.INFO -> Lit.copy(alpha = 0.85f)
        DebugLog.Level.WARN -> Sand
        DebugLog.Level.ERROR -> Hot
    }
    Text(
        e.line(), color = color, fontFamily = FontFamily.Monospace, fontSize = size.sp, lineHeight = (size + 3).sp,
        fontWeight = if (e.level == DebugLog.Level.ERROR) FontWeight.Bold else FontWeight.Normal,
        maxLines = lines, overflow = TextOverflow.Ellipsis,
    )
}

/** Compact live log: takes the place of the level meter in debug mode. Tap opens the full log. */
@Composable
fun LogConsole(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val items = rememberLogEntries(7, false)
    Column(
        modifier.clip(RoundedCornerShape(8.dp)).background(Bg).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.Bottom,
    ) {
        items.forEach { LogLine(it, 9, 1) }
    }
}

@Composable
fun DebugScreen(
    scan: ScanState,
    landscape: Boolean,
    onBack: () -> Unit,
    onShare: (minutes: Int) -> Unit,
) {
    var onlyProblems by remember { mutableStateOf(false) }
    val entries = rememberLogEntries(500, onlyProblems)
    val errors by DebugLog.errors.let { f -> androidx.compose.runtime.produceState(f.value, f) { f.collect { value = it } } }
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
        Text("Журнал", color = TextMain, fontSize = if (landscape) 22.sp else 28.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 16.dp))
        Text(
            "Зелёное — всё в порядке, янтарное — предупреждения и ошибки (их с запуска: $errors). Журнал пишется всегда, даже когда режим отладки выключен.",
            color = Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
        Text(
            "ОТПРАВИТЬ ЖУРНАЛ (Telegram, почта…)", color = Lit, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip("3 МИН", false, Lit) { onShare(3) }
            FilterChip("5 МИН", false, Lit) { onShare(5) }
            FilterChip("15 МИН", false, Lit) { onShare(15) }
            FilterChip("ВСЁ", false, Lit) { onShare(24 * 60) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip("ТОЛЬКО ПРОБЛЕМЫ", onlyProblems, Sand) { onlyProblems = !onlyProblems }
            FilterChip("ОЧИСТИТЬ", false, Sand) { DebugLog.clear() }
        }
        val scanText = when {
            scan.running -> "Проверка станций: ${scan.done}/${scan.total}, недоступно ${scan.dead}" + (if (scan.current.isNotEmpty()) " · ${scan.current}" else "") + (if (scan.note.isNotEmpty()) " · ${scan.note}" else "")
            scan.finishedAt > 0 -> "Проверка станций закончена: недоступно ${scan.dead} (${scan.note})"
            else -> "Проверка станций ещё не запускалась"
        }
        Text(scanText, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) {
            items(entries.asReversed()) { LogLine(it, 10, 6) }
        }
    }
}
