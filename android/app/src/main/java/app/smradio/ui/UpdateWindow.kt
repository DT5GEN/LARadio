package app.smradio.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import app.smradio.R
import app.smradio.debug.DebugLog
import app.smradio.update.UpdateInfo
import app.smradio.update.UpdateProblem
import app.smradio.update.UpdateStage
import app.smradio.update.UpdateState
import app.smradio.update.Updater
import kotlin.math.roundToInt

/** Updates for the settings; [fake]: a made-up one, in the hidden menu of a debug build. */
internal class Updates(val updater: Updater, val fake: HiddenSwitch?)

internal val LocalUpdates = staticCompositionLocalOf<Updates?> { null }

/** What the window of an update has to know of the phone; [bytes]: the size of the file. */
internal class UpdateFacts(val installed: String, val bytes: Long, val language: String, val metered: Boolean, val plays: Boolean, /** may it say that it is over */ val notes: Boolean = true)

internal class UpdateActions(val go: () -> Unit, val later: () -> Unit, val cancel: () -> Unit, val allow: () -> Unit, val close: () -> Unit, val allowNotes: () -> Unit = {})

/** "A newer version is out": what is new, and the way from the download to the install. Nothing begins without a press. */
@Composable
internal fun UpdateWindow(ui: UpdateState, facts: UpdateFacts, act: UpdateActions) {
    val info = ui.info ?: return
    val size = (facts.bytes / 1_048_576.0).roundToInt()
    RetroDialog(
        onDismissRequest = act.close,
        title = { Text(stringResource(R.string.update_title, info.version), color = TextMain, fontSize = 18.sp) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Said(stringResource(R.string.update_sub, facts.installed, size))
                when (ui.stage) {
                    UpdateStage.OFFER -> {
                        if (ui.problem == null) News(info, facts.language)
                        ui.problem?.let { Said(words(it, ui.percent), warn = true) }
                        if (facts.metered && ui.problem != UpdateProblem.METERED) Said(stringResource(R.string.update_metered, size), warn = true)
                        if (facts.plays && ui.problem == null) Said(stringResource(R.string.update_music))
                        if (ui.problem == null) Closes(facts, act)
                        val begun = ui.problem == UpdateProblem.NET || ui.problem == UpdateProblem.METERED
                        WindowButton(stringResource(if (begun) R.string.update_go_on else R.string.update_get), true, act.go)
                        WindowButton(stringResource(R.string.update_later), false, act.later)
                        Said(stringResource(R.string.update_stay))
                    }
                    UpdateStage.LOADING -> {
                        Said(stringResource(R.string.update_loading, ui.percent))
                        Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(Panel2)) {
                            Box(Modifier.fillMaxWidth(ui.percent / 100f).height(10.dp).background(Lit).testTag("update-bar"))
                        }
                        Said(stringResource(R.string.update_loading_hint))
                        WindowButton(stringResource(R.string.update_cancel), false, act.cancel)
                    }
                    UpdateStage.CHECKING -> Said(stringResource(R.string.update_checking))
                    UpdateStage.PERMISSION -> {
                        Said(stringResource(R.string.update_permission))
                        WindowButton(stringResource(R.string.update_settings), true, act.allow)
                        WindowButton(stringResource(R.string.update_later), false, act.later)
                    }
                    UpdateStage.READY -> {
                        ui.problem?.let { Said(words(it, ui.percent), warn = true) } ?: Said(stringResource(R.string.update_ready))
                        if (facts.plays) Said(stringResource(R.string.update_music), warn = true)
                        Closes(facts, act)
                        WindowButton(stringResource(R.string.update_install), true, act.go)
                        WindowButton(stringResource(R.string.update_later), false, act.later)
                        Said(stringResource(R.string.update_stay))
                    }
                    UpdateStage.INSTALLING -> Said(stringResource(R.string.update_installing))
                }
            }
        },
        confirmButton = { if (ui.stage != UpdateStage.OFFER && ui.stage != UpdateStage.READY && ui.stage != UpdateStage.PERMISSION) WindowWord(stringResource(R.string.close), act.close) },
    )
}

@Composable
private fun News(info: UpdateInfo, language: String) = Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    for (line in info.news(language)) Text("• $line", color = TextMain, fontSize = 15.sp, lineHeight = 20.sp)
}

/** What will be seen while it is installed, before the button is pressed. */
@Composable
private fun Closes(facts: UpdateFacts, act: UpdateActions) {
    Said(stringResource(if (facts.notes) R.string.update_closes else R.string.update_closes_silent))
    if (!facts.notes) WindowWord(stringResource(R.string.update_allow_notes), act.allowNotes)
}

/** Once, when the app is opened for the first time after an update. */
@Composable
internal fun UpdatedWindow(fresh: UpdateInfo, language: String, onRead: () -> Unit) = RetroDialog(
    onDismissRequest = onRead,
    title = { Text(stringResource(R.string.update_done, fresh.version), color = TextMain, fontSize = 18.sp) },
    text = { Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) { News(fresh, language) } },
    confirmButton = { WindowWord(stringResource(R.string.got_it), onRead) },
)

@Composable
private fun words(problem: UpdateProblem, percent: Int): String = when (problem) {
    UpdateProblem.NET -> stringResource(R.string.update_bad_net, percent)
    UpdateProblem.METERED -> stringResource(R.string.update_bad_metered)
    UpdateProblem.SERVER -> stringResource(R.string.update_bad_server)
    UpdateProblem.NO_SPACE -> stringResource(R.string.update_bad_space)
    UpdateProblem.DAMAGED -> stringResource(R.string.update_bad_file)
    UpdateProblem.WRONG_FILE -> stringResource(R.string.update_bad_other)
    UpdateProblem.OTHER_KEY -> stringResource(R.string.update_bad_key)
    UpdateProblem.RECORDING -> stringResource(R.string.update_wait_rec)
    UpdateProblem.SHOW_SOON -> stringResource(R.string.update_wait_show)
    UpdateProblem.ALARM_SOON -> stringResource(R.string.update_wait_alarm)
    UpdateProblem.REFUSED -> stringResource(R.string.update_refused)
    UpdateProblem.FAILED -> stringResource(R.string.update_failed)
}

/** The page of the phone where the notifications of this app are switched on. */
internal fun openNoteSettings(context: Context) {
    try {
        context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    } catch (e: Exception) {
        DebugLog.e("Update", "страница уведомлений не открылась: ${e.message}")
    }
}

/** The page of the phone where this app is allowed to install. */
internal fun openInstallSettings(context: Context) {
    try {
        context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()))
    } catch (e: Exception) {
        DebugLog.e("Update", "страница разрешения не открылась: ${e.message}")
    }
}
