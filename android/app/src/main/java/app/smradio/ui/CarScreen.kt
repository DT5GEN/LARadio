package app.smradio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.data.Catalog
import app.smradio.data.Genre
import app.smradio.data.Region
import app.smradio.data.Station
import app.smradio.debug.DebugLog
import app.smradio.playback.LiveDelay
import app.smradio.playback.rec.RecState
import app.smradio.text.asString
import app.smradio.text.countryName
import app.smradio.text.genreName

/**
 * Car mode: black screen, big targets, NO animation (cheap to mirror over CarLife / Miracast),
 * screen stays on. Portrait: list on top, controls at the bottom.
 * Landscape: list on the left (2/3), on the right (1/3) a big clock over the controls; one status line at the very
 * bottom, the weather in it right under ▶.
 * "♪ ТЕКСТ" puts the lyrics ([CarLyricsPage]) in place of the stations and takes them away; the way out leaves them open.
 * docs/CONCEPT.md 5.6 / 5.6a.
 */
@Composable
fun CarScreen(
    catalog: Catalog,
    favorites: Set<String>,
    ui: PlayerUi,
    regions: List<Region>,
    regionId: String,
    onRegion: (String) -> Unit,
    onPlay: (Station, List<Station>) -> Unit,
    onToggle: () -> Unit,
    onGoLive: (() -> Unit)?,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onExit: () -> Unit,
    landscape: Boolean,
    rec: RecState,
    onRec: () -> Unit,
    onRecs: () -> Unit,
    /** the weather (big): tap — wipe the glass, hold — forecast */
    weather: (@Composable () -> Unit)? = null,
    /** the lyrics of what sounds now; the button is there when a text is found */
    lyrics: CarLyrics? = null,
    /** the lyrics are open; kept in the back stack, so [onExit] leads to their usual page */
    textOpen: Boolean = false,
    onText: (Boolean) -> Unit = {},
    /** the button of [PlayerUi.offer] */
    onOffer: () -> Unit = {},
    everywhere: Everywhere = Everywhere(),
) {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    var genreId by rememberTurnSaved<String?>("car.genre") { null }
    val page = lyrics?.takeIf { textOpen }
    val showLyrics = { on: Boolean ->
        DebugLog.i("Lyrics", if (on) "машина: текст открыт" else "машина: текст закрыт")
        onText(on)
    }
    val leave: () -> Unit = { if (page == null && genreId != null) genreId = null else onExit() }
    BackHandler { leave() }
    // while the text is open its button shows that and closes it
    val lyricsButton: (@Composable () -> Unit)? = if (lyrics?.ready == true || page != null) ({
        CarTextButton(stringResource(R.string.lyrics_button), { showLyrics(page == null) }, color = if (page != null) Lit else Sand, side = 8.dp)
    }) else null

    val genre = catalog.genres.find { it.id == genreId }
    val playing = ui.isPlaying || ui.buffering || ui.reconnecting || ui.offline
    val behind = LiveDelay.isBehind(ui.behindSec)
    val recLabel = if (rec.recording) "■ ${clock(rec.seconds)}" else if (rec.armed) stringResource(R.string.car_rec_armed) else if (rec.backgroundHere) T.STOP_BACKGROUND else "● REC"
    val sub = when {
        rec.recording -> stringResource(R.string.car_recording, clock(rec.seconds)) + (rec.title?.let { "  $it" } ?: "")
        rec.armed -> stringResource(R.string.car_waiting_song)
        rec.message != null -> rec.message.asString()
        ui.failed -> stringResource(R.string.car_failed)
        ui.offline -> stringResource(R.string.car_offline)
        ui.reconnecting -> stringResource(R.string.car_reconnecting)
        ui.buffering -> stringResource(R.string.car_connecting)
        behind && ui.isPlaying -> stringResource(R.string.car_from_buffer, LiveDelay.label(ui.behindSec)) + (ui.track?.let { " · $it" }.orEmpty())
        behind && LiveDelay.isMissing(ui.missedSec) -> stringResource(R.string.car_paused_missed, LiveDelay.label(ui.behindSec), LiveDelay.missedMin(ui.missedSec))
        behind -> stringResource(R.string.car_paused_behind, LiveDelay.label(ui.behindSec))
        ui.track != null -> ui.track
        ui.isPlaying -> stringResource(R.string.car_on_air)
        else -> stringResource(R.string.car_paused)
    }

    if (landscape) {
        Column(Modifier.fillMaxSize().background(Color.Black).displayCutoutPadding().navigationBarsPadding()) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                if (page != null) CarLyricsPage(page, Modifier.weight(2f).fillMaxHeight()) else CarList(Modifier.weight(2f).fillMaxHeight(), catalog, favorites, everywhere, ui, genre, compact = true, regions = regions, regionId = regionId, onRegion = onRegion, onPlay = onPlay, onGenre = { genreId = it })
                Column(
                    Modifier.weight(1f).fillMaxHeight().padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // the time on top: in the car it is looked at most; it takes the room the buttons leave and
                    // shrinks on a low screen, the buttons never move for it
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { BigClock(most = CAR_CLOCK_HEIGHT) }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CarTextButton(if (genre != null && page == null) stringResource(R.string.car_genres) else stringResource(R.string.car_exit), leave)
                        CarTextButton(recLabel, onRec, color = ErrorRed)
                        // side by side: a fourth row would take the room of the clock
                        Row {
                            CarTextButton(stringResource(R.string.car_recs), onRecs, side = 8.dp)
                            lyricsButton?.invoke()
                        }
                    }
                    // playback at the bottom, next to the status line, under the thumb
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        CarButton(PlayerIcon.PREVIOUS, 56, onPrev)
                        CarButton(if (playing) PlayerIcon.PAUSE else PlayerIcon.PLAY, 72, onToggle, filled = true, onLongClick = onGoLive)
                        CarButton(PlayerIcon.NEXT, 56, onNext)
                    }
                }
            }
            OfferLine(ui.offer, onOffer, Modifier.background(Panel).padding(horizontal = 14.dp, vertical = 6.dp), big = true)
            Row(Modifier.fillMaxWidth().holdStation(ui.heldId, below = roomBelow()).background(Panel).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                // the same 2 : 1 as above, so the weather stands right under ▶
                Row(Modifier.weight(2f).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    val lines = rememberMarqueeSequence(if (ui.stationId != null) 2 else 1)
                    NameAndSong(
                        Modifier.weight(1f),
                        name = { MarqueeText(ui.stationName ?: stringResource(R.string.car_pick_station), modifier = Modifier.holdName(ui.heldId), color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.Bold, sequence = lines, slot = 0) },
                    ) {
                        if (ui.stationId != null) MarqueeText(
                            "   $sub", color = if (ui.failed || rec.recording) ErrorRed else Lit, fontFamily = FontFamily.Monospace, fontSize = 13.sp, sequence = lines, slot = 1,
                        )
                    }
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { weather?.invoke() }
            }
        }
        return
    }

    Column(Modifier.fillMaxSize().background(Color.Black).topInsetUnderClock().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            CarTextButton(stringResource(R.string.car_exit), onExit)
            Spacer(Modifier.weight(1f))
            weather?.invoke()
            CarTextButton(recLabel, onRec, color = ErrorRed)
            CarTextButton(stringResource(R.string.car_recs), onRecs)
        }
        if (genre != null && page == null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) { CarTextButton(stringResource(R.string.car_genres), { genreId = null }) }
        }
        if (page != null) CarLyricsPage(page, Modifier.weight(1f).fillMaxWidth()) else CarList(Modifier.weight(1f).fillMaxWidth(), catalog, favorites, everywhere, ui, genre, compact = false, regions = regions, regionId = regionId, onRegion = onRegion, onPlay = onPlay, onGenre = { genreId = it })
        Column(Modifier.fillMaxWidth().background(Panel).padding(horizontal = 16.dp, vertical = 10.dp)) {
            OfferLine(ui.offer, onOffer, Modifier.padding(bottom = 10.dp), big = true)
            if (ui.stationId != null) {
                val lines = rememberMarqueeSequence(2)
                // the room above and below is that of the panel
                Row(Modifier.holdStation(ui.heldId, above = 8.dp, below = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        MarqueeText(
                            ui.stationName ?: "", color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.fillMaxWidth().holdName(ui.heldId), sequence = lines, slot = 0,
                        )
                        MarqueeText(
                            sub ?: "", color = if (ui.failed || rec.recording) ErrorRed else Lit, fontFamily = FontFamily.Monospace, fontSize = 15.sp,
                            modifier = Modifier.fillMaxWidth(), sequence = lines, slot = 1,
                        )
                    }
                    lyricsButton?.invoke()
                }
            } else {
                Text(stringResource(R.string.car_pick_station), color = Muted, fontSize = 18.sp)
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                CarButton(PlayerIcon.PREVIOUS, 80, onPrev)
                CarButton(if (playing) PlayerIcon.PAUSE else PlayerIcon.PLAY, 96, onToggle, filled = true, onLongClick = onGoLive)
                CarButton(PlayerIcon.NEXT, 80, onNext)
            }
        }
    }
}

/** the clock of the car screen in landscape may be higher than ▶ (the column is wider than on the home screen) */
private val CAR_CLOCK_HEIGHT = 96.dp

@Composable
private fun CarList(
    modifier: Modifier,
    catalog: Catalog,
    favorites: Set<String>,
    everywhere: Everywhere,
    ui: PlayerUi,
    genre: Genre?,
    compact: Boolean,
    regions: List<Region>,
    regionId: String,
    onRegion: (String) -> Unit,
    onPlay: (Station, List<Station>) -> Unit,
    onGenre: (String) -> Unit,
) {
    val hearts = heartsOf(catalog, everywhere, favorites, regionId, playable = true)
    val favStations = hearts.stations
    LazyColumn(
        modifier,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
    ) {
        if (genre == null) {
            if (regions.size > 1) item { RegionTabs(regions, regionId, onRegion) }
            if (hearts.shown) {
                item {
                    if (!hearts.choice) CarSection(stringResource(R.string.car_favorites))
                    else BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        // the short word only where the whole one does not fit
                        val measurer = rememberTextMeasurer()
                        val letters = LocalTextStyle.current.merge(switchLetters(14.sp))
                        @Composable fun wide(what: Int) = with(LocalDensity.current) { measurer.measure(stringResource(what), letters, maxLines = 1).size.width.toDp() }
                        val short = wide(R.string.car_favorites) + 14.dp + wide(R.string.favorites_country) + wide(R.string.favorites_world) + SWITCH_REST > maxWidth
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            CarSection(stringResource(R.string.car_favorites), top = 0.dp)
                            WorldSwitch(everywhere.on, short = short, everywhere.onChange, height = CAR_SWITCH, text = 14.sp)
                        }
                    }
                }
                items(favStations, key = { "f-" + it.id }) { st ->
                    CarRow(st.frequency.replace(" FM", ""), st.name, Lit, st.id == ui.stationId, compact, sub = st.region.takeIf { hearts.world && it != regionId }?.let { countryName(it) }) { onPlay(st, favStations) }
                }
                item { CarSection(stringResource(R.string.car_genres_section)) }
            }
            items(catalog.genres.sortedBy { it.order }, key = { it.id }) { g ->
                val count = catalog.stations.count { g.id in it.genres }
                CarRow("", genreName(g), parseColor(g.color), false, compact, sub = pluralStringResource(R.plurals.stations_count, count, count)) { onGenre(g.id) }
            }
        } else {
            val list = catalog.stations.filter { genre.id in it.genres && it.playable }
            items(list, key = { it.id }) { st ->
                CarRow(st.frequency.replace(" FM", ""), st.name, parseColor(genre.color), st.id == ui.stationId, compact) { onPlay(st, list) }
            }
        }
    }
}

@Composable
private fun CarTextButton(text: String, onClick: () -> Unit, color: Color = Sand, side: Dp = 14.dp) {
    Text(
        text, color = color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = side, vertical = 16.dp),
    )
}

@Composable
private fun CarSection(text: String, top: Dp = 8.dp) {
    Text(text, color = Muted, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(top = top))
}

private val CAR_SWITCH = 48.dp

@Composable
private fun CarRow(freq: String, title: String, accent: Color, active: Boolean, compact: Boolean, sub: String? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().height(if (compact) 56.dp else 72.dp).clip(shape)
            .background(if (active) Dim else Panel2)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(8.dp).fillMaxSize().background(accent))
        if (freq.isNotEmpty()) {
            val freqMod = Modifier.width(if (compact) 68.dp else 88.dp).padding(start = 12.dp)
            SegmentNumber(freq, if (compact) 15.sp else 19.sp, freqMod) {
                Text(freq, color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = if (compact) 16.sp else 20.sp, modifier = freqMod, maxLines = 1)
            }
        } else {
            Box(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = TextMain, fontWeight = FontWeight.Bold, fontSize = if (compact) 18.sp else 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
        }
    }
}

@Composable
private fun CarButton(icon: PlayerIcon, sizeDp: Int, onClick: () -> Unit, filled: Boolean = false, onLongClick: (() -> Unit)? = null) {
    Box(
        Modifier.size(sizeDp.dp).clip(CircleShape).background(if (filled) Lit else Panel2)
            .then(if (onLongClick != null) Modifier.tapOrHold(onLongClick, onTap = onClick) else Modifier.clickable(onClick = onClick)),
        contentAlignment = Alignment.Center,
    ) {
        PlayerSign(icon, if (filled) Bg else TextMain, (sizeDp / 2.4).sp)
    }
}
