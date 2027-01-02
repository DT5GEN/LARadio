package app.smradio.ui

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.data.BufferProfile
import app.smradio.data.QualitySetting
import app.smradio.data.Settings
import app.smradio.debug.DebugLog
import app.smradio.playback.OtherAudio
import app.smradio.skins.AppIcon
import app.smradio.update.LookAnswer
import kotlinx.coroutines.delay

private val QUALITY_OPTIONS = listOf(
    R.string.settings_quality_auto to QualitySetting.AUTO,
    R.string.settings_quality_high to QualitySetting.HIGH,
    R.string.settings_quality_medium to QualitySetting.MEDIUM,
    R.string.settings_quality_low to QualitySetting.LOW,
)

private val QUALITY_HINT = mapOf(
    QualitySetting.AUTO to R.string.settings_quality_auto_hint,
    QualitySetting.HIGH to R.string.settings_quality_high_hint,
    QualitySetting.MEDIUM to R.string.settings_quality_medium_hint,
    QualitySetting.LOW to R.string.settings_quality_low_hint,
)

private val BUFFER_OPTIONS = listOf(
    R.string.settings_buffer_fast to BufferProfile.FAST,
    R.string.settings_buffer_normal to BufferProfile.NORMAL,
    R.string.settings_buffer_road to BufferProfile.ROAD,
)

private val BUFFER_HINT = mapOf(
    BufferProfile.FAST to R.string.settings_buffer_fast_hint,
    BufferProfile.NORMAL to R.string.settings_buffer_normal_hint,
    BufferProfile.ROAD to R.string.settings_buffer_road_hint,
)

private val SLEEP_OPTIONS = listOf(R.string.settings_off to 0, R.string.settings_sleep_15 to 15, R.string.settings_sleep_30 to 30, R.string.settings_sleep_60 to 60, R.string.settings_sleep_90 to 90)

/** Resolves `@StringRes` labels of a chip row in composition. */
@Composable
private fun <T> labels(options: List<Pair<Int, T>>): List<Pair<String, T>> = options.map { stringResource(it.first) to it.second }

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
    onBack: () -> Unit,
    /** the colour of the interface and the style of the digits ([LookSettings]) */
    looks: @Composable () -> Unit = {},
    /** the copy of the settings in a file ([CopySettings]) */
    copy: (@Composable () -> Unit)? = null,
    /** the updates of the app, at the line of the version */
    updates: (@Composable () -> Unit)? = null,
    /** the WEATHER section (its own view model) */
    weather: @Composable () -> Unit = {},
    /** the HEADER section: the look of the home header (its own view model, D-151) */
    header: @Composable () -> Unit = {},
    onBigLyrics: (Boolean) -> Unit = {},
    /** the user's own keys for the AI functions */
    aiCount: Int = 0,
    onAi: () -> Unit = {},
    /** what the radio does when another app plays sound */
    otherAudio: OtherAudio.Mode = OtherAudio.Mode.PAUSE,
    onOtherAudio: (OtherAudio.Mode) -> Unit = {},
    /** after music and YouTube it plays again by itself */
    afterMusic: Boolean = true,
    onAfterMusic: (Boolean) -> Unit = {},
    /** the picture of the app on the home screen */
    icon: AppIcon = AppIcon.SUNSET,
    onIcon: (AppIcon) -> Unit = {},
    /** the disturbances of the CRT look, each by itself */
    onCrtBand: (Boolean) -> Unit = {},
    onCrtJumps: (Boolean) -> Unit = {},
    /** "choose countries" on the home screen */
    onCountriesButton: (Boolean) -> Unit = {},
    /** the time of the alarm; null: it is off */
    alarm: String? = null,
    onAlarm: () -> Unit = {},
) {
    // the top line is pinned: it stays in place while the settings scroll; same action as the system back gesture
    HeadedScreen(stringResource(R.string.settings_title), onBack = { DebugLog.i("UI", "назад: стрелка (настройки)"); onBack() }) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 8.dp)) {
        ScrolledTitle(stringResource(R.string.settings_title))
        Spacer(Modifier.height(if (isLandscape() && LocalScreenPath.current == null) 18.dp else 8.dp))


        Group(stringResource(R.string.settings_group_look))
        looks()
        Spacer(Modifier.height(22.dp))

        SettingHeading(stringResource(R.string.settings_section_crt), SettingSign.TV)
        Chips(listOf(stringResource(R.string.settings_off) to 0, stringResource(R.string.settings_crt_light) to 1, stringResource(R.string.settings_crt_full) to 2, stringResource(R.string.settings_crt_hardcore) to 3), settings.crt, onCrt)
        Hint(
            when (settings.crt) {
                0 -> stringResource(R.string.settings_crt_off_hint)
                1 -> stringResource(R.string.settings_crt_light_hint)
                2 -> stringResource(R.string.settings_crt_full_hint)
                else -> stringResource(R.string.settings_crt_hardcore_hint)
            }
        )
        Hint(stringResource(R.string.settings_crt_car_note), dim = true)
        // the disturbances are drawn by the shader: from "full" up and from Android 13; the jumps only in "hardcore"
        if (settings.crt >= 2 && Build.VERSION.SDK_INT >= 33) {
            Switch(stringResource(R.string.settings_crt_band), CrtFx.on(settings.crtBand), "crt-band", onCrtBand)
            if (settings.crt >= 3) Switch(stringResource(R.string.settings_crt_jumps), CrtFx.on(settings.crtJumps), "crt-jumps", onCrtJumps)
        }
        CrtPreview()
        Spacer(Modifier.height(22.dp))

        SettingHeading(stringResource(R.string.settings_section_header), SettingSign.PHOTO)
        header()
        Spacer(Modifier.height(22.dp))

        SettingHeading(stringResource(R.string.settings_section_weather), SettingSign.CLOUD)
        weather()
        Spacer(Modifier.height(22.dp))

        SettingHeading(stringResource(R.string.settings_section_lyrics), SettingSign.NOTE)
        Chips(listOf(stringResource(R.string.settings_lyrics_usual) to false, stringResource(R.string.settings_lyrics_big) to true), settings.bigLyrics, onBigLyrics)
        Hint(stringResource(R.string.settings_lyrics_hint))
        Spacer(Modifier.height(22.dp))

        SettingHeading(stringResource(R.string.settings_section_icon), SettingSign.BOOMBOX)
        Chips(listOf(stringResource(R.string.settings_icon_sunset) to AppIcon.SUNSET, stringResource(R.string.settings_icon_night) to AppIcon.NIGHT), icon, onIcon)
        Hint(stringResource(R.string.settings_icon_hint))
        Spacer(Modifier.height(22.dp))

        SettingHeading(stringResource(R.string.settings_countries_button), SettingSign.GLOBE)
        Chips(listOf(stringResource(R.string.settings_countries_button_show) to true, stringResource(R.string.settings_countries_button_hide) to false), settings.countriesButton, onCountriesButton)
        Spacer(Modifier.height(34.dp))

        Group(stringResource(R.string.settings_group_sound))
        SettingHeading(stringResource(R.string.settings_section_quality), SettingSign.BARS)
        Chips(labels(QUALITY_OPTIONS), settings.quality, onQuality)
        Hint(stringResource(QUALITY_HINT.getValue(settings.quality)))
        Spacer(Modifier.height(22.dp))

        SettingHeading(stringResource(R.string.settings_section_buffer), SettingSign.BUFFER)
        Chips(labels(BUFFER_OPTIONS), settings.buffer, onBuffer)
        Hint(stringResource(BUFFER_HINT.getValue(settings.buffer)))
        Hint(
            stringResource(R.string.settings_buffer_note),
            dim = true,
        )
        Spacer(Modifier.height(22.dp))

        SettingHeading(stringResource(R.string.other_audio_section), SettingSign.SPEAKER)
        // in two lines: four in one do not fit on a narrow phone
        Chips(listOf(stringResource(R.string.other_audio_pause) to OtherAudio.Mode.PAUSE, stringResource(R.string.other_audio_duck) to OtherAudio.Mode.DUCK), otherAudio, onOtherAudio)
        Spacer(Modifier.height(8.dp))
        Chips(listOf(stringResource(R.string.other_audio_duck_quiet) to OtherAudio.Mode.DUCK_QUIET, stringResource(R.string.other_audio_off) to OtherAudio.Mode.OFF), otherAudio, onOtherAudio)
        if (otherAudio != OtherAudio.Mode.OFF) {
            Spacer(Modifier.height(14.dp))
            Section(stringResource(R.string.other_audio_after_music))
            Chips(listOf(stringResource(R.string.other_audio_go_on) to true, stringResource(R.string.other_audio_press) to false), afterMusic, onAfterMusic)
        }
        Hint(stringResource(R.string.other_audio_hint))
        Spacer(Modifier.height(22.dp))

        SettingHeading(stringResource(R.string.settings_section_rec), SettingSign.REC)
        Chips(listOf(stringResource(R.string.settings_rec_whole) to 2, stringResource(R.string.settings_rec_track) to 0, stringResource(R.string.settings_rec_air) to 1), settings.recMode, onRecMode)
        Hint(
            if (settings.recMode == 0)
                stringResource(R.string.settings_rec_track_hint)
            else if (settings.recMode == 2)
                stringResource(R.string.settings_rec_whole_hint)
            else
                stringResource(R.string.settings_rec_air_hint)
        )
        Spacer(Modifier.height(22.dp))

        SettingHeading(stringResource(R.string.settings_section_sleep), SettingSign.MOON)
        Chips(labels(SLEEP_OPTIONS), if (sleepEnd == null) 0 else -1, onSleep)
        if (sleepEnd != null) SleepLeft(sleepEnd)
        Hint(stringResource(R.string.settings_sleep_fade), dim = true)
        Spacer(Modifier.height(22.dp))

        SettingHeading(stringResource(R.string.alarm_caps), SettingSign.BELL)
        Text(
            (alarm ?: stringResource(R.string.alarm_is_off)) + " ›", color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel2).clickable(onClick = onAlarm).padding(14.dp).testTag("settings-alarm"),
        )
        Hint(stringResource(R.string.alarm_hint))
        Spacer(Modifier.height(34.dp))

        Group(stringResource(R.string.settings_group_stations))
        SettingHeading(stringResource(R.string.settings_section_countries), SettingSign.GLOBE)
        Text(
            stringResource(R.string.settings_countries_open), color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel2).clickable(onClick = onCountries).padding(14.dp),
        )
        Spacer(Modifier.height(22.dp))

        SettingHeading(stringResource(R.string.settings_section_scan), SettingSign.LENS)
        Chips(listOf(stringResource(R.string.settings_on) to true, stringResource(R.string.settings_off) to false), settings.healthScan, onHealthScan)
        Hint(
            stringResource(R.string.settings_scan_hint)
        )
        Spacer(Modifier.height(8.dp))
        Chips(listOf(stringResource(R.string.settings_hide_dead) to true, stringResource(R.string.settings_show_all) to false), settings.hideDead, onHideDead)
        Hint(stringResource(R.string.settings_scan_dead_rule), dim = true)
        Spacer(Modifier.height(8.dp))
        val scanLine = when {
            scan.running -> stringResource(R.string.settings_scan_running, scan.done, scan.total, scan.dead) + (if (scan.current.isNotEmpty()) " · ${scan.current}" else "")
            scan.finishedAt > 0 -> stringResource(R.string.settings_scan_done, scan.dead)
            else -> stringResource(R.string.settings_scan_never)
        }
        Text(scanLine, color = Lit, fontFamily = FontFamily.Monospace, fontSize = 12.sp, maxLines = 2)
        Text(
            if (scan.running) stringResource(R.string.settings_scan_stop) else stringResource(R.string.settings_scan_now), color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).background(Panel2).clickable { if (scan.running) onStopScan() else onScanNow() }.padding(14.dp),
        )
        Spacer(Modifier.height(34.dp))

        Group(stringResource(R.string.settings_group_rest))
        SettingHeading(stringResource(R.string.ai_section), SettingSign.STAR)
        Text(
            stringResource(R.string.ai_open) + if (aiCount > 0) "   ✦ $aiCount" else "", color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel2).clickable(onClick = onAi).padding(14.dp),
        )
        Hint(stringResource(R.string.ai_open_hint))
        Spacer(Modifier.height(22.dp))

        SettingHeading(stringResource(R.string.settings_section_debug), SettingSign.CONSOLE)
        Chips(listOf(stringResource(R.string.settings_off) to false, stringResource(R.string.settings_on) to true), settings.debug, onDebug)
        Hint(
            stringResource(R.string.settings_debug_hint)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.settings_log_open), color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel2).clickable(onClick = onOpenLog).padding(14.dp),
        )
        Text(stringResource(R.string.settings_log_share), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
        Chips(listOf(stringResource(R.string.settings_log_3) to 3, stringResource(R.string.settings_log_5) to 5, stringResource(R.string.settings_log_15) to 15), -1, onShareLog)
        Spacer(Modifier.height(34.dp))

        copy?.let { it(); Spacer(Modifier.height(22.dp)) }
        updates?.invoke()

        // seven taps open the hidden administrator screen
        var taps by remember { androidx.compose.runtime.mutableIntStateOf(0) }
        val context = LocalContext.current
        val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty() }
        val hold = stringResource(R.string.share_app_hold)
        Column(
            Modifier.fillMaxWidth().combinedClickable(onLongClickLabel = hold, onLongClick = { taps = 0; shareApp(context) }) { taps++; if (taps >= 7) { taps = 0; onAdmin() } }
                .padding(vertical = 18.dp),
        ) {
            Text("Santa Monica Radio · v$version", color = Muted.copy(alpha = 0.45f), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            Text(hold, color = Muted.copy(alpha = 0.45f), fontFamily = FontFamily.Monospace, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp))
        }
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
    val onScreen = LocalOnScreen.current
    LaunchedEffect(endAtMs) {
        while (true) {
            onScreen.awaitOnScreen()
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    val left = ((endAtMs - now) / 1000).coerceAtLeast(0)
    Hint(stringResource(R.string.settings_sleep_left, left / 60, left % 60))
}

/** A named choice between on and off. */
@Composable
private fun Switch(name: String, on: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Spacer(Modifier.height(14.dp))
    Section(name)
    Chips(listOf(stringResource(R.string.settings_on) to true, stringResource(R.string.settings_off) to false), on, onChange) { if (it) "$tag-on" else "$tag-off" }
}

/** The big heading of one of the four parts of the settings. */
@Composable
private fun Group(text: String) {
    Text(text, color = Sand, fontFamily = FontFamily.Monospace, fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
    Spacer(Modifier.padding(top = 6.dp, bottom = 16.dp).fillMaxWidth().height(1.dp).background(Line))
}

/** "Check for updates": by itself once a day, and by hand; the answer stands under the button. */
@Composable
internal fun UpdateSettings(on: Boolean, answer: LookAnswer?, onSwitch: (Boolean) -> Unit, onLook: () -> Unit) {
    SettingHeading(stringResource(R.string.update_section), SettingSign.DISK)
    Chips(listOf(stringResource(R.string.settings_on) to true, stringResource(R.string.settings_off) to false), on, onSwitch, tag = { "updates-$it" })
    Hint(stringResource(R.string.update_section_hint))
    Text(
        stringResource(R.string.update_look), color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp,
        modifier = Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel2).clickable(onClick = onLook).padding(14.dp),
    )
    val words = when (answer) {
        LookAnswer.LOOKING -> R.string.update_looking
        LookAnswer.NEWEST -> R.string.update_newest
        LookAnswer.NO_NET -> R.string.update_no_net
        LookAnswer.NO_ANSWER -> R.string.update_no_answer
        LookAnswer.OFF -> R.string.update_off_debug
        null -> null
    }
    if (words != null) Text(stringResource(words), color = Lit, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 10.dp))
}

/** The name of a choice inside a setting: neither a sign nor a line, they belong to the setting itself. */
@Composable
private fun Section(text: String) {
    Text(text, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
}

@Composable
private fun Hint(text: String, dim: Boolean = false) {
    Text(text, color = if (dim) Muted.copy(alpha = 0.7f) else Muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun <T> Chips(options: List<Pair<String, T>>, selected: T, onSelect: (T) -> Unit, tag: (T) -> String = { "" }) {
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
                    .testTag(tag(value))
                    .clickable { onSelect(value) }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (on) Bg else TextMain, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}
