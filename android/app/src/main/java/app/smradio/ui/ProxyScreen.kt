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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.data.ProxyConfig
import app.smradio.data.XrayLinks

@Composable
private fun proxyFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = TextMain, unfocusedTextColor = TextMain,
    focusedBorderColor = Lit, unfocusedBorderColor = Line,
    focusedLabelColor = Lit, unfocusedLabelColor = Muted, cursorColor = Lit,
)

private fun mask(url: String) = url.replace(Regex("//([^:@/]+):[^@/]*@"), "//$1:•••@")

/**
 * Hidden administrator screen (seven taps on the version line in Settings): ways out for stations that the provider
 * blocks. Mode "auto": the station is opened directly and, if that fails, through these profiles in order.
 * Profiles are either plain proxies (socks5://, http://) or share links (vless://, vmess://, trojan://, ss://) that the
 * embedded Xray core turns into local proxies.
 */
@Composable
fun ProxyScreen(
    config: ProxyConfig,
    tests: Map<Int, String>,
    onMode: (Int) -> Unit,
    onImport: (name: String, text: String) -> String,
    onRemove: (Int) -> Unit,
    onTest: (Int) -> Unit,
    onTestAll: () -> Unit,
    lockedCount: Int,
    onRules: () -> Unit,
    onBack: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var report by remember { mutableStateOf<String?>(null) }
    val clipboard = LocalClipboardManager.current
    Column(Modifier.fillMaxSize().topInset().padding(horizontal = 16.dp)) {
        Text(
            "‹ Назад", color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth().clickable(onClick = onBack).padding(vertical = 12.dp, horizontal = 4.dp),
        )
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
        Text("Маршрутизация", color = TextMain, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            "Для станций, которые блокирует провайдер или страна. Приложение открывает станцию напрямую, а если не вышло, " +
                "пробует профили из списка по порядку и запоминает, какой путь сработал. Встроенное ядро Xray понимает ссылки " +
                "vless://, vmess://, trojan://, ss:// — отдельный VPN-клиент не нужен.",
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
                1 -> "Сначала напрямую (4 с), затем через профили."
                else -> "Всё идёт через профили; прямое подключение не пробуется."
            } + if (config.profiles.isEmpty() && config.mode != 0) "\nСписок пуст — добавьте профили ниже, иначе режим не действует." else "",
            color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp, bottom = 18.dp),
        )

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
            Text("ПРОФИЛИ", color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (config.profiles.size > 1) FilterChip("ПРОВЕРИТЬ ВСЕ", false, Lit) { onTestAll() }
        }
        if (config.profiles.isEmpty()) {
            Text("Пока нет ни одного.", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp))
        }
        config.profiles.forEachIndexed { i, p ->
            val core = XrayLinks.isLink(p.url)
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(12.dp)).background(Panel2).padding(12.dp)) {
                Text("${i + 1}. ${p.name}", color = TextMain, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                if (core) {
                    Text(XrayLinks.label(p.url), color = Sand, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    Text(XrayLinks.target(p.url), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                } else {
                    Text(mask(p.url), color = Sand, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                }
                tests[i]?.let { Text(it, color = if (it.startsWith("✗")) ErrorRed else Lit, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)) }
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip("ПРОВЕРИТЬ", false, Lit) { onTest(i) }
                    FilterChip("УДАЛИТЬ", false, ErrorRed) { onRemove(i) }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Text("ДОБАВИТЬ", color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
        Text(
            "ВСТАВИТЬ ИЗ БУФЕРА", color = Bg, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Lit)
                .clickable {
                    val t = clipboard.getText()?.text.orEmpty()
                    report = if (t.isBlank()) "✗ Буфер обмена пуст. Скопируйте ссылки в V2RayTun (или другом клиенте) и вернитесь сюда." else onImport("", t)
                }.padding(14.dp),
        )
        Text(
            "Можно сразу все ссылки одним куском: по одной в строке, а также подписка целиком. Каждая станет отдельным профилем.",
            color = Muted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
        )
        report?.let {
            Text(it, color = if (it.startsWith("✓")) Lit else ErrorRed, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(bottom = 12.dp))
        }

        Text("ИЛИ ВРУЧНУЮ", color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
        OutlinedTextField(name, { name = it }, label = { Text("Название (необязательно)") }, singleLine = true, colors = proxyFieldColors(), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            url, { url = it; report = null }, label = { Text("Ссылка или адрес: vless://…, socks5://127.0.0.1:10808") },
            minLines = 2, maxLines = 5, colors = proxyFieldColors(), modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "ДОБАВИТЬ", color = Bg, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Sand)
                .clickable {
                    if (url.isBlank()) { report = "✗ Вставьте ссылку." } else {
                        val r = onImport(name, url)
                        report = r
                        if (r.startsWith("✓")) { name = ""; url = "" }
                    }
                }.padding(14.dp),
        )
        Text(
            "Другие форматы: socks5://логин:пароль@сервер:1080, http://логин:пароль@сервер:8080. Если на телефоне включён " +
                "системный VPN, весь трафик и так идёт через него: чтобы «напрямую» было настоящим, исключите это приложение " +
                "из VPN в настройках клиента.",
            color = Muted.copy(alpha = 0.8f), fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 10.dp, bottom = 18.dp),
        )

        Text("ПРАВИЛА ДЛЯ СТРАН", color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
        Text(
            "Правила для стран ›" + if (lockedCount > 0) "   🛡 $lockedCount" else "", color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel2).clickable(onClick = onRules).padding(14.dp),
        )
        Text(
            "Страны со щитом открываются только через профили, без попытки напрямую.",
            color = Muted.copy(alpha = 0.8f), fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
        )
        }
    }
}
