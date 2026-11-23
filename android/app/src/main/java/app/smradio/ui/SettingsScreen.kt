package app.smradio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.data.BufferProfile
import app.smradio.data.QualitySetting
import app.smradio.data.Settings
import kotlinx.coroutines.delay

private val QUALITY_OPTIONS = listOf(
    "Авто" to QualitySetting.AUTO,
    "Высокое" to QualitySetting.HIGH,
    "Среднее" to QualitySetting.MEDIUM,
    "Экономия" to QualitySetting.LOW,
)

private val QUALITY_HINT = mapOf(
    QualitySetting.AUTO to "По Wi-Fi — лучший поток. В мобильной сети и после частых запинок само переходит на более лёгкий поток (если у станции он есть).",
    QualitySetting.HIGH to "Всегда самый качественный поток станции.",
    QualitySetting.MEDIUM to "Золотая середина: потоки примерно 64–96 кбит/с.",
    QualitySetting.LOW to "Минимум трафика (до 48 кбит/с). Для слабой связи.",
)

private val BUFFER_OPTIONS = listOf(
    "Быстрый" to BufferProfile.FAST,
    "Обычный" to BufferProfile.NORMAL,
    "Дорога" to BufferProfile.ROAD,
)

private val BUFFER_HINT = mapOf(
    BufferProfile.FAST to "Звук через ~1 с. Запас маленький — для хорошей связи.",
    BufferProfile.NORMAL to "Звук через ~3 с, 6 повторных подключений при обрыве.",
    BufferProfile.ROAD to "Звук через ~6 с, запас до 10 минут, 12 повторных подключений. Для дороги и слабой связи.",
)

private val SLEEP_OPTIONS = listOf("Выкл" to 0, "15" to 15, "30" to 30, "60" to 60, "90" to 90)

@Composable
fun SettingsScreen(
    settings: Settings,
    sleepEnd: Long?,
    onQuality: (QualitySetting) -> Unit,
    onBuffer: (BufferProfile) -> Unit,
    onSleep: (Int) -> Unit,
    onCrt: (Int) -> Unit,
    onRecMode: (Int) -> Unit,
    scan: app.smradio.data.ScanState,
    onHealthScan: (Boolean) -> Unit,
    onHideDead: (Boolean) -> Unit,
    onScanNow: () -> Unit,
    onStopScan: () -> Unit,
    onDebug: (Boolean) -> Unit,
    onOpenLog: () -> Unit,
    onShareLog: (Int) -> Unit,
    onCountries: () -> Unit,
    onAdmin: () -> Unit,
    lockedCount: Int,
    onRules: () -> Unit,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize().topInset().padding(horizontal = 16.dp)) {
        // pinned: stays in place while the settings scroll; same action as the system back gesture
        Text(
            "‹ Назад", color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth()
                .clickable { app.smradio.debug.DebugLog.i("UI", "назад: стрелка (настройки)"); onBack() }
                .padding(vertical = 12.dp, horizontal = 4.dp),
        )
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 8.dp)) {
        Text("Настройки", color = TextMain, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(18.dp))


        Section("СТРАНЫ")
        Text(
            "Выбрать страны и обновить станции ›", color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel2).clickable(onClick = onCountries).padding(14.dp),
        )
        Spacer(Modifier.height(22.dp))

        Section("КАЧЕСТВО ПОТОКА")
        Chips(QUALITY_OPTIONS, settings.quality, onQuality)
        Hint(QUALITY_HINT[settings.quality] ?: "")
        Spacer(Modifier.height(22.dp))

        Section("БУФЕР И СВЯЗЬ")
        Chips(BUFFER_OPTIONS, settings.buffer, onBuffer)
        Hint(BUFFER_HINT[settings.buffer] ?: "")
        Hint(
            "Радио идёт в реальном времени, поэтому запас не накапливается быстрее воспроизведения. " +
                "Главная защита от обрывов — автоматическое переподключение: при потере сети плеер ждёт её и сам продолжает эфир.",
            dim = true,
        )
        Spacer(Modifier.height(22.dp))

        Section("ЗАПИСЬ (REC)")
        Chips(listOf("Один трек" to 0, "Целая песня" to 2, "Эфир" to 1), settings.recMode, onRecMode)
        Hint(
            if (settings.recMode == 0)
                "Пишется одна песня: запись сама останавливается, когда начинается джингл, реклама или другой трек. Если песня началась до того, как вы открыли станцию, она сохранится не с начала."
            else if (settings.recMode == 2)
                "Только целые песни. Если нажали REC посреди песни, начало которой не поймано, кнопка «взводится» («ЖДУ») и записывает следующую песню с первой секунды, до её конца. Если песня началась уже после подключения, она пишется сразу целиком — начало берётся из буфера последних 15 минут. Повторное нажатие во время ожидания начинает запись сразу (с текущего момента), крестик рядом отменяет ожидание. Начало песни подтверждается вибрацией и красной строкой «● ЗАПИСЬ»."
            else
                "Пишется эфир подряд, с песнями, джинглами и рекламой, начиная с текущего момента. Остановить — кнопкой СТОП (не дольше 3 часов). Сохраняется как «Эфир» в списке записей."
        )
        Spacer(Modifier.height(22.dp))


        Section("СТИЛЬ ЭЛТ")
        Chips(listOf("Выкл" to 0, "Лёгкий" to 1, "Полный" to 2, "Хардкор" to 3), settings.crt, onCrt)
        Hint(
            when (settings.crt) {
                0 -> "Чистый экран без эффектов."
                1 -> "Строки развёртки, свечение текста, затемнённые углы. Почти не тратит заряд."
                2 -> "Выпуклый экран, шум плёнки, лёгкая рябь и раз в 15–20 секунд телевизионная помеха. Нужен Android 13+, заметнее разряжает батарею."
                else -> "Старый монитор: только зелёный и янтарный, крупное зерно, сильные строки, редкие «прыжки» картинки по вертикали и частые помехи. Нужен Android 13+, расходует заряд."
            }
        )
        Hint("Эффекты работают и в режиме «Машина».", dim = true)
        CrtPreview()
        Spacer(Modifier.height(22.dp))
        Section("ПРОВЕРКА СТАНЦИЙ")
        Chips(listOf("Вкл" to true, "Выкл" to false), settings.healthScan, onHealthScan)
        Hint(
            "Пока приложение работает, оно по одной станции раз в 5 секунд пробует подключиться (без прослушивания, несколько КБ на станцию) " +
                "и узнаёт, какие станции сейчас недоступны. Сначала проверяются страны из вкладок главного экрана, потом все остальные загруженные."
        )
        Spacer(Modifier.height(8.dp))
        Chips(listOf("Скрывать недоступные" to true, "Показывать все" to false), settings.hideDead, onHideDead)
        Hint("Станция считается недоступной после двух неудачных проверок подряд. Сети без интернета на результат не влияют.", dim = true)
        Spacer(Modifier.height(8.dp))
        val scanLine = when {
            scan.running -> "Идёт: ${scan.done}/${scan.total} · недоступно ${scan.dead}" + (if (scan.current.isNotEmpty()) " · ${scan.current}" else "")
            scan.finishedAt > 0 -> "Закончено: недоступно ${scan.dead}"
            else -> "Ещё не запускалась"
        }
        Text(scanLine, color = Lit, fontFamily = FontFamily.Monospace, fontSize = 12.sp, maxLines = 2)
        Text(
            if (scan.running) "■ ОСТАНОВИТЬ ПРОВЕРКУ" else "↻ ПРОВЕРИТЬ ВСЕ СЕЙЧАС", color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).background(Panel2).clickable { if (scan.running) onStopScan() else onScanNow() }.padding(14.dp),
        )
        Spacer(Modifier.height(22.dp))

        Section("РЕЖИМ ОТЛАДКИ")
        Chips(listOf("Выкл" to false, "Вкл" to true), settings.debug, onDebug)
        Hint(
            "Вместо индикатора уровня внизу показывается журнал событий: команды, нажатия, подключения к потокам, состояние плеера, сеть, ошибки. " +
                "Зелёное — норма, янтарное — предупреждения и ошибки. Журнал пишется всегда, переключатель только показывает его."
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Открыть журнал ›", color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel2).clickable(onClick = onOpenLog).padding(14.dp),
        )
        Text("Быстро отправить журнал за последние…", color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
        Chips(listOf("3 мин" to 3, "5 мин" to 5, "15 мин" to 15), -1) { onShareLog(it) }
        Spacer(Modifier.height(22.dp))

        Section("ТАЙМЕР СНА, МИН")
        Chips(SLEEP_OPTIONS, if (sleepEnd == null) 0 else -1, onSleep)
        if (sleepEnd != null) SleepLeft(sleepEnd)
        Hint("В последние 15 секунд звук плавно затихает.", dim = true)
        Spacer(Modifier.height(22.dp))

        Section("ПРАВИЛА ДЛЯ СТРАН")
        Text(
            "Правила для стран ›" + if (lockedCount > 0) "   🛡 $lockedCount" else "", color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel2).clickable(onClick = onRules).padding(14.dp),
        )
        Hint("Страны со щитом открываются только через VPN, без попытки напрямую.", dim = true)
        Spacer(Modifier.height(24.dp))
        // seven taps open the hidden administrator screen
        var taps by remember { androidx.compose.runtime.mutableIntStateOf(0) }
        Text(
            "Santa Monica Radio · v0.1.0", color = Muted.copy(alpha = 0.45f), fontFamily = FontFamily.Monospace, fontSize = 11.sp,
            modifier = Modifier.fillMaxWidth().clickable { taps++; if (taps >= 7) { taps = 0; onAdmin() } }.padding(vertical = 18.dp),
        )
        }
    }
}

/** A small sample of the home screen right under the effect chips: the change is visible at the moment of the tap. */
@Composable
private fun CrtPreview() {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp).clip(shape).background(Panel2).border(BorderStroke(1.dp, Line), shape).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("105.9", color = Sand, fontSize = 18.sp, fontFamily = FontFamily.Monospace)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text("POWER 106", color = Lit, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text("Hip-Hop", color = Muted, fontSize = 13.sp)
        }
        Text("♥", color = Sand, fontSize = 24.sp)
    }
}

@Composable
private fun SleepLeft(endAtMs: Long) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(endAtMs) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    val left = ((endAtMs - now) / 1000).coerceAtLeast(0)
    Hint("Выключится через %d:%02d".format(left / 60, left % 60))
}

@Composable
private fun Section(text: String) {
    Text(text, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
}

@Composable
private fun Hint(text: String, dim: Boolean = false) {
    Text(text, color = if (dim) Muted.copy(alpha = 0.7f) else Muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun <T> Chips(options: List<Pair<String, T>>, selected: T, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((label, value) in options) {
            val on = value == selected
            val shape = RoundedCornerShape(10.dp)
            Box(
                Modifier
                    .weight(1f)
                    .clip(shape)
                    .background(if (on) Lit else Panel2)
                    .border(BorderStroke(1.dp, if (on) Lit else Line), shape)
                    .clickable { onSelect(value) }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (on) Bg else TextMain, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}
