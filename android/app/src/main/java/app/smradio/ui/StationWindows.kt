package app.smradio.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.data.DEFAULT_GENRES
import app.smradio.data.Station
import app.smradio.data.flagOf
import app.smradio.debug.DebugLog
import app.smradio.playback.StationLink
import app.smradio.playback.rec.RecPress
import app.smradio.text.asString
import app.smradio.text.countryName
import app.smradio.text.genreName

/** A station held long, by its id: its window opens. Null: nothing opens here. */
internal val LocalStationHold = staticCompositionLocalOf<((String) -> Unit)?> { null }

/** What is held in the player: the station that sounds, not a recording of the listener's own. */
internal val PlayerUi.heldId: String? get() = stationId.takeIf { !fromRecording }

/**
 * Holding the block of the playing station does what holding its row does. [above], [below]: free room around it that is
 * held too and moves nothing, so a thin line is still as high as a finger (D-232).
 */
internal fun Modifier.holdStation(id: String?, above: Dp = 0.dp, below: Dp = 0.dp): Modifier = composed {
    val hold = LocalStationHold.current
    if (hold == null || id == null) return@composed Modifier
    val now by rememberUpdatedState(hold)
    val haptic = LocalHapticFeedback.current
    Modifier
        .layout { measurable, limits ->
            val over = above.roundToPx()
            val more = over + below.roundToPx()
            val block = measurable.measure(limits.offset(vertical = more))
            layout(block.width, block.height - more) { block.place(0, -over) }
        }
        .pointerInput(id) { detectTapGestures(onLongPress = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); now(id) }) }
        .padding(top = above, bottom = below)
}

/** The same for a screen reader, at the name itself: the block around it has no words of its own. */
internal fun Modifier.holdName(id: String?): Modifier = composed {
    val hold = LocalStationHold.current
    if (hold == null || id == null) return@composed Modifier
    val label = stringResource(R.string.station_hold)
    Modifier.semantics(mergeDescendants = true) { onLongClick(label) { hold(id); true } }
}

/** The room under a line at the bottom of the screen, where the system draws its own bar. */
@Composable
internal fun roomBelow(): Dp = with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() }

/** What can be done with a station besides playing it: to share it and to make it a favourite. */
@Composable
internal fun StationWindow(station: Station, favorite: Boolean, onShare: () -> Unit, onFavorite: () -> Unit, onClose: () -> Unit) = RetroDialog(
    onDismissRequest = onClose,
    text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StationSign(station.region, station.name, station.genres.firstOrNull())
            if (StationLink.isOwn(station.id)) Said(stringResource(R.string.share_own_station)) else WindowButton(stringResource(R.string.share_station), true, onShare)
            WindowButton(stringResource(if (favorite) R.string.favorite_remove else R.string.favorite_add), false, onFavorite)
        }
    },
    confirmButton = { WindowWord(stringResource(R.string.close), onClose) },
)

/** What sounds now and what a switch would do to it. */
internal class SoundsNow(val name: String?, val stationId: String?, val rec: RecPress.Switched?)

/** "A station was shared with you": nothing is touched until a button is pressed. */
@Composable
internal fun SharedStationWindow(
    ui: SharedStationUi,
    now: SoundsNow,
    favorite: Boolean,
    /** its country is one of the listener's tabs, so the favourite is seen there */
    mine: Boolean,
    onPlay: () -> Unit,
    onFavorite: () -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit,
) = RetroDialog(
    onDismissRequest = onClose,
    title = { Text(stringResource(R.string.shared_title), color = TextMain, fontSize = 18.sp) },
    text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val station = ui.station
            if (ui.link != null) StationSign(station?.region ?: ui.link.country, station?.name ?: ui.link.name.ifEmpty { ui.link.id }, station?.genres?.firstOrNull())
            when {
                ui.link == null -> Said(stringResource(R.string.shared_bad_link))
                ui.searching -> Said(stringResource(R.string.shared_searching))
                station != null -> {
                    val here = station.id == now.stationId
                    if (now.name != null) Said(if (here) stringResource(R.string.shared_plays_already) else stringResource(R.string.shared_plays_now, now.name))
                    if (!here && now.rec != null) Said(
                        stringResource(
                            when (now.rec) {
                                RecPress.Switched.SONG_GOES_ON -> R.string.shared_rec_song
                                RecPress.Switched.AIR_GOES_ON -> R.string.shared_rec_air
                                RecPress.Switched.SAVED_NOW -> R.string.shared_rec_saved
                            },
                        ),
                        warn = true,
                    )
                    if (!station.playable) Said(stringResource(R.string.no_stream), warn = true)
                    else if (!here) WindowButton(stringResource(R.string.shared_play), true, onPlay)
                    WindowButton(stringResource(if (favorite) R.string.favorite_remove else R.string.favorite_add), false, onFavorite)
                    if (favorite && !mine) Said(stringResource(R.string.countries_not_mine))
                }
                else -> {
                    Said(ui.error?.asString() ?: stringResource(R.string.shared_missing), warn = true)
                    WindowButton(stringResource(R.string.shared_retry), true, onRetry)
                }
            }
        }
    },
    confirmButton = { WindowWord(stringResource(if (ui.station != null) R.string.shared_later else R.string.close), onClose) },
)

/** The flag, the name, "country · genre". */
@Composable
private fun StationSign(region: String, name: String, genre: String?) {
    Text(flagOf(if (region == "la") "us" else region), fontSize = 34.sp)
    Text(name, color = TextMain, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 25.sp, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
    val style = DEFAULT_GENRES.find { it.id == genre }?.let { genreName(it) }
    Text(listOfNotNull(countryName(region), style).joinToString(" · "), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 13.sp, textAlign = TextAlign.Center)
}

@Composable
internal fun Said(text: String, warn: Boolean = false) =
    Text(text, color = if (warn) Sand else Muted, fontSize = 14.sp, lineHeight = 19.sp, textAlign = TextAlign.Center)

@Composable
internal fun WindowButton(text: String, main: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier.fillMaxWidth().clip(shape).background(if (main) Lit else Panel2).border(BorderStroke(1.dp, if (main) Lit else Line), shape)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (main) Bg else Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun WindowWord(text: String, onClick: () -> Unit) =
    Text(text, color = Sand, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onClick).padding(12.dp))

/** "KCRW 89.9 · Los Angeles" and the link under it, to the app the listener chooses. */
internal fun shareStation(context: Context, station: Station) {
    val link = StationLink.of(station.id, station.region, station.name) ?: return DebugLog.w("Share", "у станции ${station.id} не бывает ссылки")
    DebugLog.i("Share", "поделиться станцией ${station.id}")
    shareText(context, "${station.name} · ${context.countryName(station.region)}\n${link.url}")
}

/** GitHub leads from here to the newest release by itself. */
private const val APP_LINK = "https://github.com/DT5GEN/LARadio/releases/latest"

/** What the app is and where to get it (D-287). */
internal fun shareApp(context: Context) {
    DebugLog.i("Share", "поделиться приложением")
    shareText(context, context.getString(R.string.share_app_text) + "\n" + APP_LINK)
}

private fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    try {
        context.startActivity(Intent.createChooser(send, context.getString(R.string.share_chooser)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        DebugLog.e("Share", "окно отправки не открылось: ${e.message}")
    }
}
