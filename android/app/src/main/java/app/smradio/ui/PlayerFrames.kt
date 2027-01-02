package app.smradio.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import app.smradio.R
import app.smradio.debug.DebugLog
import app.smradio.playback.rec.RecPlayState
import app.smradio.ui.nav.Destination
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The play controls: the saved recording's while one plays, otherwise the radio's (no "live" and no power-off). */
internal class PlayControls(
    val toggle: () -> Unit,
    val goLive: (() -> Unit)?,
    val powerOff: (() -> Unit)?,
    val prev: () -> Unit,
    val next: () -> Unit,
) {
    companion object {
        fun of(vm: PlayerViewModel, recMode: Boolean): PlayControls =
            if (recMode) PlayControls(vm::toggleRecPlay, null, null, vm::previousRec, vm::nextRec)
            else PlayControls(vm::togglePlay, vm::goLive, vm::powerOff, vm::previous, vm::next)
    }
}

/** The button of a screen: the second press closes what the first one opened. */
private fun AppModels.toggle(d: Destination) {
    nav.toggle(d)
    DebugLog.i("UI", "кнопка $d: ${if (d in nav.stack.value.entries) "открыто" else "закрыто вторым нажатием"}")
}

/** "TXT" in the panel: shown when the song has a text, marked when the text follows the song. */
internal class LyricsButton(val ready: Boolean, val synced: Boolean, val open: () -> Unit)

/** Portrait: the section screen with the player panel at the bottom. */
@Composable
internal fun PortraitFrame(
    m: AppModels,
    ui: PlayerUi,
    controls: PlayControls,
    recPlay: RecPlayState,
    debug: Boolean,
    lyrics: LyricsButton,
    onOfficial: () -> Unit,
    corner: (@Composable () -> Unit)?,
    /** false while something is typed: the room over the keyboard belongs to the screen */
    panel: Boolean = true,
    content: @Composable () -> Unit,
) {
    val vm = m.player
    val nav by m.nav.stack.collectAsState()
    val eq by vm.eq.collectAsState()
    val rec by vm.rec.collectAsState()
    val runningShows by m.recordings.running.collectAsState()
    PortraitScaffold(
        bottomBar = {
            if (panel) MiniPlayer(
                ui = ui,
                recPlay = recPlay,
                onRecSeek = vm::seekRec,
                onRecStop = vm::stopRec,
                onToggle = controls.toggle,
                onGoLive = controls.goLive,
                onPowerOff = controls.powerOff,
                onPrev = controls.prev,
                onNext = controls.next,
                onOfficial = onOfficial,
                eqOn = eq.works,
                onEq = { m.toggle(Destination.Eq) },
                rec = rec,
                onRec = ticking(vm::toggleRecord),
                bufferedSec = vm.bufferedSec,
                sleepEnd = m.settings.sleepEnd,
                debug = debug,
                onLog = { m.nav.open(Destination.Log) },
                onCancelArm = ticking(vm::cancelArm),
                onStopBackground = vm::stopBackground,
                // "TXT" in the info row instead of a tab over the screen (it covered the lyrics and other screens)
                lyricsReady = lyrics.ready,
                lyricsSynced = lyrics.synced,
                onLyrics = lyrics.open,
                eqOpen = Destination.Eq in nav.entries,
                lyricsOpen = Destination.Lyrics in nav.entries,
                corner = corner,
                onOffer = vm::acceptOffer,
                scheduled = runningShows.firstOrNull()?.let { s ->
                    stringResource(R.string.rec_scheduled_running, s.stationName, SimpleDateFormat("HH:mm", Locale.US).format(Date(s.endMs)))
                },
            )
        },
        content = content,
    )
}

/** The room of a portrait screen: the section above, the player panel below. */
@Composable
internal fun PortraitScaffold(bottomBar: @Composable () -> Unit, content: @Composable () -> Unit) {
    Scaffold(
        containerColor = Bg,
        // the top belongs to the screens: they keep the room of the camera themselves, and the scaffold's own insets
        // have it too since Material 3 1.4
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
        bottomBar = bottomBar,
    ) { padding ->
        // consumed: the keyboard is counted from here, not from the edge of the screen once more
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) { content() }
    }
}

/** Landscape: the controls around the section screen, everything a little smaller. */
@Composable
internal fun LandscapeFrame(
    m: AppModels,
    ui: PlayerUi,
    controls: PlayControls,
    canBack: Boolean,
    lyrics: LyricsButton,
    onCar: () -> Unit,
    onOfficial: () -> Unit,
    weather: (@Composable () -> Unit)?,
    content: @Composable () -> Unit,
) {
    val vm = m.player
    val nav by m.nav.stack.collectAsState()
    val eq by vm.eq.collectAsState()
    val rec by vm.rec.collectAsState()
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density * SIDE_SCALE, d.fontScale)) {
        LandscapeShell(
            ui = ui,
            eqOn = eq.works,
            rec = rec,
            onRec = ticking(vm::toggleRecord),
            canBack = canBack,
            onBack = m.nav::back,
            onToggle = controls.toggle,
            onGoLive = controls.goLive,
            onPowerOff = controls.powerOff,
            onPrev = controls.prev,
            onNext = controls.next,
            onEq = { m.toggle(Destination.Eq) },
            onSettings = { m.toggle(Destination.Settings) },
            onCar = onCar,
            onRecs = { m.toggle(Destination.Recordings) },
            onOfficial = onOfficial,
            onLyrics = lyrics.open,
            lyricsReady = lyrics.ready,
            lyricsSynced = lyrics.synced,
            isOpen = { it in nav.entries },
            weather = weather,
            onOffer = vm::acceptOffer,
            content = content,
        )
    }
}
