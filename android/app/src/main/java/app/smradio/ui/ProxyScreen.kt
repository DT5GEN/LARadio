package app.smradio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.data.ProxyConfig

@Composable
private fun proxyFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = TextMain, unfocusedTextColor = TextMain,
    focusedBorderColor = Lit, unfocusedBorderColor = Line,
    focusedLabelColor = Lit, unfocusedLabelColor = Muted, cursorColor = Lit,
)

private fun mask(url: String) = url.replace(Regex("//([^:@/]+):[^@/]*@"), "//$1:•••@")

/**
 * Hidden administrator screen (seven taps on the version line in Settings): ways out for stations that the provider
 * blocks. Mode "auto": the station is opened directly and, if that fails, through these proxies in order.
 */
@Composable
fun ProxyScreen(
    config: ProxyConfig,
    tests: Map<Int, String>,
    onMode: (Int) -> Unit,
    onAdd: (name: String, url: String) -> String?,
    onRemove: (Int) -> Unit,
    onTest: (Int) -> Unit,
    onBack: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().topInset().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            "‹ Назад", color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
            modifier = Modifier.clickable(onClick = onBack).padding(vertical = 10.dp, horizontal = 4.dp),
        )
        Text("Маршрутизация", color = TextMain, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            "Для станций, которые блокирует провайдер или страна. Приложение открывает станцию напрямую, а если не вышло, " +
                "пробует прокси из списка по порядку и запоминает, какой путь сработал.",
            color = Muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp, bottom = 14.dp),
        )

        Text("РЕЖИМ", color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip("ВЫКЛ", config.mode == 0, Lit) { onMode(0) }
            FilterChip("АВТО", config.mode == 1, Lit) { onMode(1) }
            FilterChip("ВСЕГДА", config.mode == 2, Lit) { onMode(2) }
        }
        Text(
            when (config.mode) {
                0 -> "Прокси не используются."
                1 -> "Сначала напрямую (4 с), затем через прокси."
                else -> "Всё идёт через прокси; прямое подключение не пробуется."
            } + if (config.profiles.isEmpty() && config.mode != 0) "\nСписок пуст — добавьте прокси ниже, иначе режим не действует." else "",
            color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp, bottom = 18.dp),
        )

        Text("ПРОКСИ", color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
        if (config.profiles.isEmpty()) {
            Text("Пока нет ни одного.", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp))
        }
        config.profiles.forEachIndexed { i, p ->
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(12.dp)).background(Panel2).padding(12.dp)) {
                Text("${i + 1}. ${p.name}", color = TextMain, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(mask(p.url), color = Sand, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                tests[i]?.let { Text(it, color = if (it.startsWith("✗")) ErrorRed else Lit, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)) }
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip("ПРОВЕРИТЬ", false, Lit) { onTest(i) }
                    FilterChip("УДАЛИТЬ", false, ErrorRed) { onRemove(i) }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Text("ДОБАВИТЬ", color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
        OutlinedTextField(name, { name = it }, label = { Text("Название (необязательно)") }, singleLine = true, colors = proxyFieldColors(), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(url, { url = it; error = null }, label = { Text("Адрес, напр. socks5://127.0.0.1:10808") }, singleLine = true, colors = proxyFieldColors(), modifier = Modifier.fillMaxWidth())
        error?.let { Text(it, color = ErrorRed, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
        Spacer(Modifier.height(8.dp))
        Text(
            "ДОБАВИТЬ ПРОКСИ", color = Bg, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Lit)
                .clickable { error = onAdd(name, url); if (error == null) { name = ""; url = "" } }.padding(14.dp),
        )
        Text(
            "Форматы: socks5://127.0.0.1:10808 (локальный порт VPN-клиента в режиме «только прокси»), socks5://логин:пароль@сервер:1080, " +
                "http://логин:пароль@сервер:8080. Пока VPN-приложение включено как системный VPN, весь трафик и так идёт через него: " +
                "чтобы «напрямую» было настоящим, исключите это приложение из VPN в настройках клиента.",
            color = Muted.copy(alpha = 0.8f), fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 10.dp, bottom = 24.dp),
        )
    }
}
