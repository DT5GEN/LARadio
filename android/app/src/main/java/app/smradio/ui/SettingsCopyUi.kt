package app.smradio.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.RadioActivity
import app.smradio.copy.SettingsCopies
import app.smradio.copy.SettingsCopy
import app.smradio.debug.DebugLog
import app.smradio.text.language
import java.io.ByteArrayOutputStream
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The buttons of the copy in the settings; null: there is none. [onUndo] is there for a day after a restore. */
internal class CopyButtons(val onSave: () -> Unit, val onRestore: () -> Unit, val onUndo: (() -> Unit)?)

internal val LocalCopyButtons = staticCompositionLocalOf<CopyButtons?> { null }

/** The windows where the phone asks for the place of the file; the app sees only what is chosen there. */
@Composable
internal fun rememberCopyButtons(vm: SettingsCopyViewModel, canUndo: Boolean, restart: () -> Unit): CopyButtons {
    val context = LocalContext.current
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> if (uri != null) vm.save { CopyFile.write(context, uri, it) } }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.look { CopyFile.read(context, uri) } }
    fun ask(what: () -> Unit) = try { what() } catch (e: Exception) { DebugLog.e(SettingsCopies.TAG, "окно выбора места не открылось: ${e.message}"); vm.look { throw e } }
    return CopyButtons(
        onSave = { ask { create.launch("SantaMonicaRadio-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".json") } },
        // file managers name the kind of such a file each in its own way
        onRestore = { ask { open.launch(arrayOf("*/*")) } },
        onUndo = if (canUndo) ({ vm.undo(restart) }) else null,
    )
}

internal object CopyFile {
    fun write(context: Context, uri: Uri, text: String) {
        try {
            requireNotNull(context.contentResolver.openOutputStream(uri, "wt")) { "no stream" }.use { it.write(text.toByteArray()) }
        } catch (e: Exception) {
            // the phone has made the file already; half of one is of no use
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
            throw e
        }
    }

    /** Null: bigger than any copy. */
    fun read(context: Context, uri: Uri): String? = requireNotNull(context.contentResolver.openInputStream(uri)) { "no stream" }.use { from ->
        val out = ByteArrayOutputStream()
        val part = ByteArray(65_536)
        while (true) {
            val n = from.read(part)
            if (n < 0) break
            out.write(part, 0, n)
            if (out.size() > SettingsCopy.MOST_BYTES) return null
        }
        out.toString("UTF-8")
    }
}

/** The app begins anew: the settings are read only when it starts. */
internal fun startAnew(context: Context) {
    DebugLog.i(SettingsCopies.TAG, "перезапуск приложения")
    DebugLog.flush()
    context.startActivity(Intent.makeRestartActivityTask(Intent(context, RadioActivity::class.java).component))
    Runtime.getRuntime().exit(0)
}

@Composable
internal fun CopySettings(buttons: CopyButtons) {
    SettingHeading(stringResource(R.string.copy_section), SettingSign.FOLDER)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CopyButton(stringResource(R.string.copy_save), Modifier.weight(1f), buttons.onSave)
        CopyButton(stringResource(R.string.copy_restore), Modifier.weight(1f), buttons.onRestore)
    }
    buttons.onUndo?.let { CopyButton(stringResource(R.string.copy_undo), Modifier.padding(top = 8.dp).fillMaxWidth(), it) }
    Text(stringResource(R.string.copy_hint), color = Muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun CopyButton(text: String, modifier: Modifier, onClick: () -> Unit) = Box(
    modifier.fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(Panel2).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 14.dp),
    contentAlignment = Alignment.Center,
) { Text(text, color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, textAlign = TextAlign.Center) }

/** What is in the file and what comes of it; nothing is replaced without the button. */
@Composable
internal fun CopyWindow(ui: CopyUi, onRestore: () -> Unit, onUndo: () -> Unit, onClose: () -> Unit) {
    val offer = (ui as? CopyUi.Offer)?.copy
    val done = (ui as? CopyUi.Done)?.said
    RetroDialog(
        onDismissRequest = onClose,
        title = if (offer == null) null else ({ Text(stringResource(R.string.copy_section), color = TextMain, fontSize = 18.sp) }),
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (ui) {
                    is CopyUi.Offer -> {
                        Said(stringResource(R.string.copy_from, DateFormat.getDateTimeInstance(DateFormat.LONG, DateFormat.SHORT, language().locale).format(Date(ui.copy.timeMs)), ui.copy.version))
                        Text(inside(ui.copy), color = TextMain, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.fillMaxWidth())
                        Said(stringResource(R.string.copy_replaces), warn = true)
                        WindowButton(stringResource(R.string.copy_restore), true, onRestore)
                        WindowButton(stringResource(R.string.update_later), false, onClose)
                    }
                    CopyUi.Saved -> Said(stringResource(R.string.copy_saved))
                    CopyUi.NotSaved -> Said(stringResource(R.string.copy_not_saved), warn = true)
                    CopyUi.NotOpened -> Said(stringResource(R.string.copy_not_opened), warn = true)
                    CopyUi.Recording -> Said(stringResource(R.string.copy_recording), warn = true)
                    is CopyUi.Wrong -> Said(
                        stringResource(
                            when (ui.why) {
                                SettingsCopy.Wrong.ALIEN -> R.string.copy_alien
                                SettingsCopy.Wrong.DAMAGED -> R.string.copy_damaged
                                SettingsCopy.Wrong.NEWER -> R.string.copy_newer
                                SettingsCopy.Wrong.TOO_BIG -> R.string.copy_too_big
                            },
                        ),
                        warn = true,
                    )
                    is CopyUi.Done -> {
                        Said(
                            stringResource(
                                when (ui.said) {
                                    SettingsCopies.Said.RESTORED -> R.string.copy_restored
                                    SettingsCopies.Said.UNDONE -> R.string.copy_undone
                                    SettingsCopies.Said.FAILED -> R.string.copy_failed
                                },
                            ),
                            warn = ui.said == SettingsCopies.Said.FAILED,
                        )
                        if (done == SettingsCopies.Said.RESTORED) WindowButton(stringResource(R.string.update_cancel), false, onUndo)
                    }
                }
            }
        },
        confirmButton = { if (offer == null) WindowWord(stringResource(if (done != null) R.string.got_it else R.string.close), onClose) },
    )
}

/** "Favourites: 12" and so on, only what there is. */
@Composable
private fun inside(copy: SettingsCopy): String = listOf(
    R.string.copy_favorites to copy.favorites, R.string.copy_stations to copy.stations.size, R.string.copy_alarms to copy.alarms.count { it.enabled },
    R.string.copy_plans to copy.plans.size, R.string.copy_texts to copy.texts.size, R.string.copy_photos to copy.photos,
).filter { it.second > 0 }.map { (name, n) -> "• " + stringResource(name, n) }.let { listOf("• " + stringResource(R.string.copy_look)) + it }.joinToString("\n")
