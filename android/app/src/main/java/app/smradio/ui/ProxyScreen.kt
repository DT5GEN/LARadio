package app.smradio.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.data.ProxyConfig
import app.smradio.text.UiText
import app.smradio.text.asString
import app.smradio.text.resolve
import app.smradio.xray.XrayLinks

private fun mask(url: String) = url.replace(Regex("//([^:@/]+):[^@/]*@"), "//$1:•••@")

/**
 * Hidden administrator screen (seven taps on the version line in Settings): ways out for stations that the provider
 * blocks. Mode "auto": the station is opened directly and, if that fails, through these profiles in order.
 * Profiles are either plain proxies (socks5://, http://) or share links (vless://, vmess://, trojan://, ss://) that the
 * embedded Xray core turns into local proxies.
 */
@Composable
internal fun ProxyScreen(
    config: ProxyConfig,
    tests: Map<Int, UiText>,
    onMode: (Int) -> Unit,
    onImport: (name: String, text: String) -> UiText,
    onRemove: (Int) -> Unit,
    onTest: (Int) -> Unit,
    onTestAll: () -> Unit,
    lockedCount: Int,
    onRules: () -> Unit,
    aiCount: Int,
    onAi: () -> Unit,
    onWeatherTest: () -> Unit = {},
    boost: Boolean = false,
    onBoost: (Boolean) -> Unit = {},
    /** the press on the clock opens the board of the phone */
    board: HiddenSwitch = HiddenSwitch(),
    /** the countries are chosen in the old list */
    oldCountries: HiddenSwitch = HiddenSwitch(),
    /** the weather glass over the whole screen instead of the light one */
    glassFull: HiddenSwitch = HiddenSwitch(),
    /** a made-up update, to look at its sign and window; only in a debug build */
    fakeUpdate: HiddenSwitch? = null,
    onBack: () -> Unit,
) {
    // a plain remember: an address may hold a password, it must not go into the saved state
    val name = remember { TextFieldState() }
    val url = remember { TextFieldState() }
    var report by remember { mutableStateOf<String?>(null) }
    OnTyped(url) { if (it.isNotEmpty()) report = null }
    val context = LocalContext.current
    // profiles are hard to get again, so removal always asks first
    var toRemove by remember { mutableStateOf<Int?>(null) }
    val clipboard = LocalClipboardManager.current
    HeadedScreen(stringResource(R.string.proxy_title), onBack) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
        ScrolledTitle(stringResource(R.string.proxy_title))
        Text(
            stringResource(R.string.proxy_intro),
            color = Muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp, bottom = 14.dp),
        )

        Text(stringResource(R.string.proxy_section_mode), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(stringResource(R.string.proxy_mode_off), config.mode == 0, Lit) { onMode(0) }
            FilterChip(stringResource(R.string.proxy_mode_auto), config.mode == 1, Lit) { onMode(1) }
            FilterChip(stringResource(R.string.proxy_mode_always), config.mode == 2, Lit) { onMode(2) }
        }
        Text(
            when (config.mode) {
                0 -> stringResource(R.string.proxy_mode_off_hint)
                1 -> stringResource(R.string.proxy_mode_auto_hint)
                else -> stringResource(R.string.proxy_mode_always_hint)
            } + if (config.profiles.isEmpty() && config.mode != 0) stringResource(R.string.proxy_mode_empty_hint) else "",
            color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp, bottom = 18.dp),
        )

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
            Text(stringResource(R.string.proxy_section_profiles), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (config.profiles.size > 1) FilterChip(stringResource(R.string.proxy_test_all), false, Lit) { onTestAll() }
        }
        if (config.profiles.isEmpty()) {
            Text(stringResource(R.string.proxy_none), color = Muted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp))
        }
        config.profiles.forEachIndexed { i, p ->
            val core = XrayLinks.isLink(p.url)
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(12.dp)).background(Panel2).padding(12.dp)) {
                Text("${i + 1}. ${p.name}", color = TextMain, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                if (core) {
                    Text(XrayLinks.label(p.url, stringResource(R.string.proxy_no_tls)), color = Sand, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    Text(XrayLinks.target(p.url), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                } else {
                    Text(mask(p.url), color = Sand, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                }
                tests[i]?.asString()?.let { Text(it, color = if (it.startsWith("✗")) ErrorRed else Lit, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)) }
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(stringResource(R.string.proxy_test), false, Lit) { onTest(i) }
                    FilterChip(stringResource(R.string.proxy_remove), false, ErrorRed) { toRemove = i }
                }
            }
        }
        val removing = toRemove?.let { i -> config.profiles.getOrNull(i)?.let { i to it } }
        removing?.let { (i, p) ->
            RetroDialog(
                onDismissRequest = { toRemove = null },
                title = { Text(stringResource(R.string.proxy_remove_title), color = TextMain) },
                text = {
                    Text(
                        stringResource(R.string.proxy_remove_text, "${i + 1}. ${p.name}", if (XrayLinks.isLink(p.url)) XrayLinks.label(p.url, stringResource(R.string.proxy_no_tls)) else mask(p.url)),
                        color = Muted,
                    )
                },
                confirmButton = {
                    Text(
                        stringResource(R.string.proxy_remove), color = ErrorRed, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { onRemove(i); toRemove = null }.padding(12.dp),
                    )
                },
                dismissButton = {
                    Text(stringResource(R.string.cancel), color = Sand, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { toRemove = null }.padding(12.dp))
                },
            )
        }

        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.proxy_add), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
        val clipboardEmpty = stringResource(R.string.proxy_clipboard_empty)
        Text(
            stringResource(R.string.proxy_paste), color = Bg, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Lit)
                .clickable {
                    val t = clipboard.getText()?.text.orEmpty()
                    report = if (t.isBlank()) clipboardEmpty else onImport("", t).resolve(context)
                }.padding(14.dp),
        )
        Text(
            stringResource(R.string.proxy_paste_hint),
            color = Muted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
        )
        report?.let {
            Text(it, color = if (it.startsWith("✓")) Lit else ErrorRed, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(bottom = 12.dp))
        }

        Text(stringResource(R.string.proxy_section_manual), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
        RetroField(name, stringResource(R.string.proxy_name), Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        RetroField(url, stringResource(R.string.proxy_url), Modifier.fillMaxWidth(), lines = TextFieldLineLimits.MultiLine(2, 5))
        Spacer(Modifier.height(8.dp))
        val linkMissing = stringResource(R.string.proxy_link_missing)
        Text(
            stringResource(R.string.proxy_add), color = Bg, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Sand)
                .clickable {
                    if (url.text.isBlank()) { report = linkMissing } else {
                        val r = onImport(name.text.toString(), url.text.toString()).resolve(context)
                        report = r
                        if (r.startsWith("✓")) { name.clearText(); url.clearText() }
                    }
                }.padding(14.dp),
        )
        Text(
            stringResource(R.string.proxy_formats_hint),
            color = Muted.copy(alpha = 0.8f), fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 10.dp, bottom = 18.dp),
        )

        Text(stringResource(R.string.proxy_section_rules), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
        Text(
            stringResource(R.string.proxy_rules_open) + if (lockedCount > 0) "   🛡 $lockedCount" else "", color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel2).clickable(onClick = onRules).padding(14.dp),
        )
        Text(
            stringResource(R.string.proxy_rules_hint),
            color = Muted.copy(alpha = 0.8f), fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp, bottom = 18.dp),
        )

        Text(stringResource(R.string.ai_section), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
        Text(
            stringResource(R.string.ai_open) + if (aiCount > 0) "   ✦ $aiCount" else "", color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel2).clickable(onClick = onAi).padding(14.dp),
        )
        Text(
            stringResource(R.string.ai_open_hint),
            color = Muted.copy(alpha = 0.8f), fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp, bottom = 18.dp),
        )

        Text(stringResource(R.string.weather_test_section), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
        Text(
            stringResource(R.string.weather_test_open), color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel2).clickable(onClick = onWeatherTest).padding(14.dp),
        )

        Text(stringResource(R.string.screen_section), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(stringResource(R.string.screen_boost_off), !boost, Lit) { onBoost(false) }
            FilterChip(stringResource(R.string.screen_boost_on), boost, Lit) { onBoost(true) }
        }
        Text(
            stringResource(R.string.screen_hint),
            color = Muted.copy(alpha = 0.8f), fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp),
        )
        Hidden(R.string.board_section, R.string.board_section_hint, "board", board)
        Hidden(R.string.glass_full_section, R.string.glass_full_hint, "glass-full", glassFull)
        Hidden(R.string.old_countries_section, R.string.old_countries_hint, "old-countries", oldCountries)
        if (fakeUpdate != null) Hidden(R.string.fake_update_section, R.string.fake_update_hint, "fake-update", fakeUpdate)
        Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Hidden(name: Int, hint: Int, tag: String, switch: HiddenSwitch) {
    Text(stringResource(name), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.testTag("$tag-off")) { FilterChip(stringResource(R.string.settings_off), !switch.on, Lit) { switch.set(false) } }
        Box(Modifier.testTag("$tag-on")) { FilterChip(stringResource(R.string.settings_on), switch.on, Lit) { switch.set(true) } }
    }
    Text(stringResource(hint), color = Muted.copy(alpha = 0.8f), fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp))
}
