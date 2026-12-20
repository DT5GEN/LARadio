package app.smradio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.ai.AiConfig
import app.smradio.ai.AiKinds
import app.smradio.ai.AiRoutes
import app.smradio.debug.DebugLog
import app.smradio.text.UiText
import app.smradio.text.asString

@Composable
private fun aiFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = TextMain, unfocusedTextColor = TextMain,
    focusedBorderColor = Lit, unfocusedBorderColor = Line,
    focusedLabelColor = Lit, unfocusedLabelColor = Muted, cursorColor = Lit,
    focusedPlaceholderColor = Muted.copy(alpha = 0.6f), unfocusedPlaceholderColor = Muted.copy(alpha = 0.6f),
)

/** "sk-or-v1-184…523": enough to tell keys apart, never the whole key on screen. */
private fun maskKey(k: String) = if (k.length <= 10) "•••" else k.take(9) + "…" + k.takeLast(3)

/**
 * The user's AI services for "the meaning of the song" and "the detailed analysis". They
 * are tried in this order; if one does not answer, the next one does, and the one that answered goes first next time.
 * [showRoutes]: opened from the hidden menu, where each service can be given its way out.
 */
@Composable
fun AiServicesScreen(
    config: AiConfig,
    tests: Map<String, UiText>,
    onAdd: (kind: String, name: String, key: String, model: String, deepModel: String, baseUrl: String) -> UiText?,
    onRemove: (String) -> Unit,
    onMove: (String, Int) -> Unit,
    onTest: (String) -> Unit,
    onRoute: (String) -> Unit,
    onRouteAll: (String) -> Unit,
    onAutoOpen: (Boolean) -> Unit,
    onBack: () -> Unit,
    showRoutes: Boolean = false,
) {
    var kind by remember { mutableStateOf(AiKinds.ALL.first().id) }
    var name by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var deep by remember { mutableStateOf("") }
    var base by remember { mutableStateOf("") }
    var report by remember { mutableStateOf<UiText?>(null) }
    var toRemove by remember { mutableStateOf<String?>(null) }
    var added by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val uri = LocalUriHandler.current
    val k = AiKinds.of(kind)
    Column(Modifier.fillMaxSize().topInset().padding(horizontal = 16.dp)) {
        Text(
            stringResource(R.string.back), color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth().clickable(onClick = onBack).padding(vertical = 12.dp, horizontal = 4.dp),
        )
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.ai_title), color = TextMain, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
            Text(stringResource(R.string.ai_intro), color = Muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp, bottom = 14.dp))

            // one route for all services, like the mode of the station routing; each card can still differ
            if (showRoutes) {
                Text(stringResource(R.string.ai_section_route), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                val common = config.profiles.map { it.route }.distinct().singleOrNull() ?: if (config.profiles.isEmpty()) config.route else null
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(stringResource(R.string.ai_route_all_auto), common == AiRoutes.AUTO, Lit) { onRouteAll(AiRoutes.AUTO) }
                    FilterChip(stringResource(R.string.ai_route_all_vpn), common == AiRoutes.VPN, Lit) { onRouteAll(AiRoutes.VPN) }
                    FilterChip(stringResource(R.string.ai_route_all_direct), common == AiRoutes.DIRECT_ONLY, Lit) { onRouteAll(AiRoutes.DIRECT_ONLY) }
                }
                Text(stringResource(R.string.ai_route_hint), color = Muted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp, bottom = 16.dp))
            }

            if (config.profiles.isNotEmpty()) {
                Text(stringResource(R.string.ai_section_open), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(stringResource(R.string.ai_open_tap), !config.autoOpen, Lit) { onAutoOpen(false) }
                    FilterChip(stringResource(R.string.ai_open_auto), config.autoOpen, Lit) { onAutoOpen(true) }
                }
                Text(stringResource(R.string.ai_open_mode_hint), color = Muted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp, bottom = 16.dp))
            }

            Text(stringResource(R.string.ai_section_list), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
            if (config.profiles.isEmpty()) Text(stringResource(R.string.ai_none_yet), color = Muted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp))
            config.profiles.forEachIndexed { i, p ->
                Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(12.dp)).background(Panel2).padding(12.dp)) {
                    Text("${i + 1}. ${p.name}", color = TextMain, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(AiKinds.of(p.kind).label + " · " + maskKey(p.apiKey), color = Sand, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    Text(stringResource(R.string.ai_models, p.model, p.deep), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    tests[p.id]?.asString()?.let {
                        Text(it, color = if (it.startsWith("✗")) ErrorRed else Lit, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                    Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(stringResource(R.string.proxy_test), false, Lit) { onTest(p.id) }
                        if (showRoutes) FilterChip(
                            stringResource(
                                when (p.route) {
                                    AiRoutes.VPN -> R.string.ai_route_vpn
                                    AiRoutes.DIRECT_ONLY -> R.string.ai_route_direct
                                    else -> R.string.ai_route_auto
                                },
                            ),
                            p.route != AiRoutes.AUTO, Sand,
                        ) { onRoute(p.id) }
                        if (i > 0) FilterChip("↑", false, Sand) { onMove(p.id, -1) }
                        if (i < config.profiles.size - 1) FilterChip("↓", false, Sand) { onMove(p.id, 1) }
                        FilterChip(stringResource(R.string.proxy_remove), false, ErrorRed) { toRemove = p.id }
                    }
                }
            }
            config.profiles.firstOrNull { it.id == toRemove }?.let { p ->
                AlertDialog(
                    onDismissRequest = { toRemove = null },
                    containerColor = Panel,
                    title = { Text(stringResource(R.string.ai_remove_title), color = TextMain) },
                    text = { Text(stringResource(R.string.ai_remove_text, p.name, maskKey(p.apiKey)), color = Muted) },
                    confirmButton = {
                        Text(stringResource(R.string.proxy_remove), color = ErrorRed, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onRemove(p.id); toRemove = null }.padding(12.dp))
                    },
                    dismissButton = {
                        Text(stringResource(R.string.cancel), color = Sand, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { toRemove = null }.padding(12.dp))
                    },
                )
            }

            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.ai_section_add), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (x in AiKinds.ALL) FilterChip(x.label, x.id == kind, Lit) { kind = x.id; report = null; added = false }
            }
            Text(
                when (kind) {
                    AiKinds.GEMINI -> stringResource(R.string.ai_hint_gemini)
                    AiKinds.OPENROUTER -> stringResource(R.string.ai_hint_openrouter)
                    AiKinds.ZAI -> stringResource(R.string.ai_hint_zai)
                    AiKinds.CLAUDE -> stringResource(R.string.ai_hint_claude)
                    else -> stringResource(R.string.ai_hint_openai)
                },
                color = Muted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
            )
            if (k.keyPage.isNotEmpty()) Text(
                stringResource(R.string.ai_key_page), color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 8.dp).clip(RoundedCornerShape(10.dp)).background(Panel2)
                    .clickable { DebugLog.i("AI", "страница ключей: ${k.id}"); runCatching { uri.openUri(k.keyPage) } }.padding(12.dp),
            )
            OutlinedTextField(
                key, { key = it; report = null; added = false }, label = { Text(stringResource(R.string.ai_key)) }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), colors = aiFieldColors(), modifier = Modifier.fillMaxWidth(),
            )
            Text(
                stringResource(R.string.ai_paste_key), color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(8.dp)).clickable { key = clipboard.getText()?.text?.trim().orEmpty(); report = null }.padding(8.dp),
            )
            OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.ai_name)) }, placeholder = { Text(k.label) }, singleLine = true, colors = aiFieldColors(), modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(model, { model = it }, label = { Text(stringResource(R.string.ai_model)) }, placeholder = { Text(k.model) }, singleLine = true, colors = aiFieldColors(), modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(deep, { deep = it }, label = { Text(stringResource(R.string.ai_deep_model)) }, placeholder = { Text(k.deepModel.ifBlank { stringResource(R.string.ai_same_model) }) }, singleLine = true, colors = aiFieldColors(), modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(base, { base = it }, label = { Text(stringResource(R.string.ai_address)) }, placeholder = { Text(k.baseUrl.ifBlank { "https://…/v1" }) }, singleLine = true, colors = aiFieldColors(), modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.ai_add), color = Bg, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Lit)
                    .clickable {
                        val why = onAdd(kind, name, key, model, deep, base)
                        report = why
                        added = why == null
                        if (why == null) { name = ""; key = ""; model = ""; deep = ""; base = "" }
                    }.padding(14.dp),
            )
            if (added) Text(stringResource(R.string.ai_added), color = Lit, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
            report?.asString()?.let { Text("✗ $it", color = ErrorRed, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp)) }
            Text(stringResource(R.string.ai_privacy), color = Muted.copy(alpha = 0.8f), fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 12.dp, bottom = 24.dp))
        }
    }
}
