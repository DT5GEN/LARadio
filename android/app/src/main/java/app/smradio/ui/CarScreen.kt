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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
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
    val text = lyrics?.text ?: SongText.NONE
    val textKey = @Composable { place: Modifier -> CarTextKey(text, page != null, ui, { showLyrics(page == null) }, place, if (landscape) 2.dp else 0.dp) }

    val genre = catalog.genres.find { it.id == genreId }
    val behind = LiveDelay.isBehind(ui.behindSec)
    val subColor = if (rec.recording) LED_RED else if (rec.armed || rec.message != null) Sand else statusColor(ui)
    val held = rememberPlayHeld(ui)
    val sub = when {
        rec.recording -> stringResource(R.string.car_recording, clock(rec.seconds)) + (rec.title?.let { "  $it" } ?: "")
        // the answer to a press first, then what it waits for
        rec.message != null -> rec.message.asString()
        rec.armed -> stringResource(R.string.car_waiting_song)
        ui.off -> stringResource(R.string.radio_off)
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

    @Composable fun List(modifier: Modifier, compact: Boolean) =
        if (page != null) CarLyricsPage(page, modifier) else CarList(modifier, catalog, favorites, everywhere, ui, genre, compact = compact, regions = regions, regionId = regionId, onRegion = onRegion, onPlay = onPlay, onGenre = { genreId = it })

    if (landscape) {
        val left = ButtonSide.left
        Column(Modifier.fillMaxSize().background(Color.Black).displayCutoutPadding().navigationBarsPadding()) {
            SideBySide(Modifier.weight(1f).fillMaxWidth(), 2f / 3, left, { List(Modifier.fillMaxSize(), compact = true) }) {
                BoxWithConstraints(Modifier.fillMaxSize().background(Panel).testTag("side-keys").padding(horizontal = 5.dp, vertical = 4.dp)) {
                    val wide = maxWidth
                    val clockHigh = minOf(maxHeight - (LED_HIGH + LED_GAP + CAR_SIDE_ROUND + KEY_TRAVEL) - CAR_KEY - 6.dp, CAR_CLOCK_HEIGHT + 40.dp).coerceAtLeast(0.dp)
                    Column(Modifier.fillMaxSize()) {
                        // the time on top: in the car it is looked at most; it takes the room the keys leave and shrinks on a low
                        // screen, the keys never move for it
                        Box(Modifier.fillMaxWidth().height(clockHigh).testTag("upper-display").glass().padding(top = 4.dp, bottom = 2.dp, start = 4.dp, end = 4.dp)) { BigClock(most = CAR_CLOCK_HEIGHT) }
                        Row(Modifier.fillMaxWidth().padding(top = 2.dp).height(CAR_KEY)) {
                            val place = Modifier.weight(1f).fillMaxHeight()
                            PressKey(leave, place, paint = KeyPaint.AMBER, seed = 81, inset = 2.dp) { KeyWord(if (genre != null && page == null) stringResource(R.string.car_genres) else stringResource(R.string.car_exit), it, 15.sp) }
                            PressKey(onRecs, place, paint = KeyPaint.AMBER, seed = 82, inset = 2.dp) { KeyWord(stringResource(R.string.car_recs), it, 15.sp) }
                            textKey(place)
                        }
                        Spacer(Modifier.weight(1f))
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            val lift = (CAR_SIDE_ROUND - CAR_SIDE_ARROW) / 2
                            val record = @Composable { UnderLed({ RecLamp(rec) }, lift) { RecKey(rec, onRec, Modifier.size(CAR_SIDE_REC, CAR_SIDE_ARROW + KEY_TRAVEL), 12.sp) } }
                            if (left) record()
                            val size = TransportSize.of(wide - CAR_SIDE_REC - 4.dp, CAR_SIDE_ROUND, CAR_SIDE_ARROW, 22.sp, CAR_SIDE_ARROW)
                            UnderLed({ AirLamp(ui) }) { Transport(ui, size, onPrev, onNext) { PlayKey(ui, 28.sp, onToggle, onGoLive, null, held, it) } }
                            if (!left) record()
                        }
                    }
                }
            }
            OfferLine(ui.offer, onOffer, Modifier.background(Panel).padding(horizontal = 14.dp, vertical = 6.dp), big = true)
            TightLines { SideBySide(Modifier.fillMaxWidth().holdStation(ui.heldId, below = roomBelow()).padding(horizontal = 4.dp, vertical = 3.dp).testTag("lower-display").glass().heightIn(min = lowerHigh() + 6.dp), 2f / 3, left, {
                Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    val lines = rememberMarqueeSequence(if (ui.stationId != null) 2 else 1)
                    NameAndSong(
                        Modifier.weight(1f),
                        name = { MarqueeText(ui.stationName ?: stringResource(R.string.car_pick_station), modifier = Modifier.holdName(ui.heldId), color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.Bold, sequence = lines, slot = 0) },
                    ) {
                        if (ui.stationId != null) MarqueeText("   $sub", color = subColor, fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.answers(rec), sequence = lines, slot = 1, urgent = rec.refusedAt != null)
                    }
                }
            }) { Row(Modifier.padding(horizontal = 6.dp), if (left) Arrangement.Start else Arrangement.End, Alignment.CenterVertically) { weather?.let { Box(Modifier.testTag("side-weather")) { it() } } } } }
        }
        return
    }

    Column(Modifier.fillMaxSize().background(Color.Black).topInsetUnderClock().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            CarTextButton(stringResource(R.string.car_exit), onExit)
            // the line is as high as with the recording in it: nothing under it has moved
            Text(T.REC, Modifier.width(0.dp).alpha(0f).clearAndSetSemantics {}.padding(vertical = 16.dp), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, softWrap = false)
            CarTextButton(stringResource(R.string.car_recs), onRecs)
        }
        if (genre != null && page == null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) { CarTextButton(stringResource(R.string.car_genres), { genreId = null }) }
        }
        List(Modifier.weight(1f).fillMaxWidth(), compact = false)
        BoxWithConstraints(Modifier.fillMaxWidth().background(Panel).padding(start = PANEL_SIDE, end = PANEL_SIDE, top = 6.dp, bottom = 6.dp)) {
            val wide = maxWidth
            Column(Modifier.fillMaxWidth()) {
                OfferLine(ui.offer, onOffer, Modifier.padding(bottom = 8.dp), big = true)
                val lines = rememberMarqueeSequence(2)
                // the room above and below is that of the panel
                TightLines { Row(Modifier.fillMaxWidth().testTag("display").glass().padding(horizontal = 12.dp, vertical = 6.dp).holdStation(ui.heldId, above = 6.dp, below = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        if (ui.stationId == null) Text(stringResource(R.string.car_pick_station), color = Muted, fontSize = 18.sp)
                        else {
                            MarqueeText(
                                ui.stationName ?: "", color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.fillMaxWidth().holdName(ui.heldId), sequence = lines, slot = 0,
                            )
                            MarqueeText(sub ?: "", color = subColor, fontFamily = FontFamily.Monospace, fontSize = 15.sp, modifier = Modifier.fillMaxWidth().answers(rec).heightIn(min = with(LocalDensity.current) { 21.sp.toDp() }), sequence = lines, slot = 1, urgent = rec.refusedAt != null)
                        }
                    }
                    weather?.let { Box(Modifier.padding(start = 8.dp)) { it() } }
                } }
                Row(Modifier.fillMaxWidth().padding(top = 5.dp), Arrangement.SpaceBetween) {
                    val side = if (wide < 330.dp) 48.dp else 62.dp
                    val size = TransportSize.of(minOf(wide - side * 2 - 6.dp, 300.dp), CAR_ROUND, CAR_ARROW, 32.sp, CAR_ARROW)
                    val lift = (CAR_ROUND - CAR_ARROW) / 2
                    UnderLed({ LedLamp(if (text != SongText.NONE) Lit else null, tag = "led-text") }, lift) { textKey(Modifier.size(side, CAR_ARROW + KEY_TRAVEL)) }
                    UnderLed({ AirLamp(ui) }) { Transport(ui, size, onPrev, onNext) { PlayKey(ui, 40.sp, onToggle, onGoLive, null, held, it) } }
                    UnderLed({ RecLamp(rec) }, lift) { RecKey(rec, onRec, Modifier.size(side, CAR_ARROW + KEY_TRAVEL), 13.sp) }
                }
            }
        }
    }
}

/** The lyrics in the car: the word breathes three times for a new song and is steady then, not to draw the eyes from the road. */
@Composable
private fun CarTextKey(text: SongText, open: Boolean, ui: PlayerUi, onClick: () -> Unit, modifier: Modifier, inset: Dp) {
    val light = breathing(text == SongText.TIMED && ui.isPlaying && !open, songOf(ui), Breath.IN_CAR)
    val press = ticking(onClick)
    Box(modifier.songTextSays(text, open, press), propagateMinConstraints = true) {
        PressKey(onClick, Modifier.fillMaxSize(), open, enabled = open || text != SongText.NONE, seed = 83, inset = inset) { ink ->
            BoxWithConstraints(Modifier.padding(horizontal = 3.dp), Alignment.Center) {
                val measurer = rememberTextMeasurer()
                val word = stringResource(R.string.lyrics_button)
                val wide = measurer.measure(word, LocalTextStyle.current.merge(TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp)), maxLines = 1, softWrap = false).size.width
                LampWord(text, fitting(15.sp, wide, constraints.maxWidth), open, light, ink = ink)
            }
        }
    }
}

/** no smaller than the round buttons were */
private val CAR_ROUND = 96.dp
private val CAR_ARROW = 80.dp
private val CAR_SIDE_ROUND = 72.dp
private val CAR_SIDE_ARROW = 56.dp
private val CAR_SIDE_REC = 52.dp
private val CAR_KEY = 54.dp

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
