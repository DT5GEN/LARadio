package app.smradio.ui

import app.smradio.text.genreName
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.data.Genre
import app.smradio.data.Station
import kotlin.math.roundToInt

/** The stations of a genre under the dial of all the [genres] of the country; [onGenre]: the dial stands at another one. */
@Composable
internal fun GenreScreen(
    genre: Genre,
    landscape: Boolean,
    stations: List<Station>,
    favorites: Set<String>,
    currentId: String?,
    onBack: () -> Unit,
    onPlay: (Station, List<Station>) -> Unit,
    onFavorite: (String) -> Unit,
    onOfficial: (String) -> Unit,
    genres: List<Genre> = listOf(genre),
    onGenre: (String) -> Unit = {},
) {
    Column(Modifier.fillMaxSize()) {
        val addressed = LocalScreenPath.current != null
        if (!landscape || addressed) ScreenHeader(genreName(genre), onBack, color = parseColor(genre.color))
        val at = genres.indexOfFirst { it.id == genre.id }.coerceAtLeast(0)
        val dial = rememberDial(genres.map { genreName(it) }, at)
        // the genre was changed by something else than the dial; not while it is being turned
        LaunchedEffect(genre.id, dial) { if (!dial.turn.turning && dial.turn.index != at) dial.turn.put(at) }
        val high = with(LocalDensity.current) { (DIAL_HIGH + DIAL_GAP).toPx() }
        // another genre begins from its first station, with the dial in sight
        val list = key(genre.id) { rememberLazyListState() }
        val slide = remember(list, high) { DialSlide(list, high) }
        val seen by animateFloatAsState(if (dial.turn.turning) 0.55f else 1f, label = "list")
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().nestedScroll(slide)) {
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = seen; compositingStrategy = CompositingStrategy.ModulateAlpha },
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = DIAL_HIGH + DIAL_GAP, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (landscape && !addressed) item {
                    Text(genreName(genre), color = parseColor(genre.color), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                }
                items(stations, key = { it.id }) { station ->
                    StationRow(station, station.id == currentId, station.id in favorites, { onPlay(station, stations) }, { onFavorite(station.id) }, { onOfficial(station.id) })
                }
            }
            GenreDial(
                dial,
                // the frame of the dial is as wide as the stations; a finger going up or down over it scrolls them
                Modifier.offset { IntOffset(0, -slide.hidden.roundToInt()) }.scrollable(list, Orientation.Vertical, reverseDirection = true)
                    .background(Bg).padding(start = 16.dp - DIAL_SIDE, end = 16.dp - DIAL_SIDE, bottom = DIAL_GAP),
            ) { i -> genres.getOrNull(i)?.let { if (it.id != genre.id) onGenre(it.id) } }
        }
    }
}

private val DIAL_GAP = 8.dp

/** The dial goes up out of sight with the stations and comes back as soon as they are scrolled down; it never stops half-way. */
private class DialSlide(private val list: LazyListState, private val high: Float) : NestedScrollConnection {
    var hidden by mutableFloatStateOf(0f)
        private set

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        hidden = (hidden - consumed.y).coerceIn(0f, high)
        return Offset.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        // near the top there is nothing under it but its own empty place
        val top = list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < high
        val to = if (hidden > high / 2 && !top) high else 0f
        if (hidden != to) animate(hidden, to) { v, _ -> hidden = v }
        return Velocity.Zero
    }
}
