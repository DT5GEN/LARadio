package app.smradio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.data.Catalog
import app.smradio.data.Genre
import app.smradio.data.Region
import app.smradio.data.Station
import app.smradio.skins.HeaderSkin
import kotlinx.coroutines.delay

@Composable
internal fun HomeScreen(
    catalog: Catalog,
    regions: List<Region>,
    regionId: String,
    onRegion: (String) -> Unit,
    favorites: Set<String>,
    currentId: String?,
    landscape: Boolean,
    onGenre: (Genre) -> Unit,
    onSettings: () -> Unit,
    onCar: () -> Unit,
    onRecs: () -> Unit,
    onCountries: () -> Unit,
    onPlay: (Station, List<Station>) -> Unit,
    onFavorite: (String) -> Unit,
    onOfficial: (String) -> Unit,
    /** the header look with its photos (D-151) */
    header: HeaderSkinUi = HeaderSkinUi(),
    onHeaderRotate: () -> Unit = {},
    onHeaderPhoto: (app.smradio.skins.LoadedPhoto) -> Unit = {},
    /** the download of this country's stations: what an empty tab says */
    sync: CountrySyncState = CountrySyncState(),
    onSync: () -> Unit = {},
    /** "choose countries" in the line of the first heading; hidden in the settings */
    countriesButton: Boolean = true,
) {
    Column(Modifier.fillMaxSize()) {
        // pinned: title and buttons stay in place, only the lists below scroll
        if (!landscape) HomeHeader(onRecs, onCar, onSettings, header, onHeaderRotate, onHeaderPhoto)
        CountryStations(
            catalog, regions, regionId, onRegion, favorites, currentId, landscape, onGenre, onCountries.takeIf { countriesButton }, onPlay, onFavorite, onOfficial, sync, onSync,
            Modifier.weight(1f),
        )
    }
}

/** A country looked into from the address line: its favourites and genres under its address, without the tabs of the three. */
@Composable
internal fun GuestScreen(
    catalog: Catalog,
    regionId: String,
    favorites: Set<String>,
    currentId: String?,
    landscape: Boolean,
    onGenre: (Genre) -> Unit,
    onPlay: (Station, List<Station>) -> Unit,
    onFavorite: (String) -> Unit,
    onOfficial: (String) -> Unit,
    sync: CountrySyncState,
    onSync: () -> Unit,
    onBack: () -> Unit,
) = Column(Modifier.fillMaxSize()) {
    ScreenHeader("", onBack)
    CountryStations(catalog, emptyList(), regionId, {}, favorites, currentId, landscape, onGenre, null, onPlay, onFavorite, onOfficial, sync, onSync, Modifier.weight(1f))
}

/** The favourites and the genres of one country; [choose]: "choose countries" in the line of the first heading. */
@Composable
private fun CountryStations(
    catalog: Catalog,
    regions: List<Region>,
    regionId: String,
    onRegion: (String) -> Unit,
    favorites: Set<String>,
    currentId: String?,
    landscape: Boolean,
    onGenre: (Genre) -> Unit,
    choose: (() -> Unit)?,
    onPlay: (Station, List<Station>) -> Unit,
    onFavorite: (String) -> Unit,
    onOfficial: (String) -> Unit,
    sync: CountrySyncState,
    onSync: () -> Unit,
    modifier: Modifier,
) {
    val favStations = catalog.stations.filter { it.id in favorites }
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (regions.size > 1) item { RegionTabs(regions, regionId, onRegion, textSize = if (landscape) 15.5.sp else 12.sp) }
        if (favStations.isNotEmpty()) {
            item { FirstTitle(T.FAVORITES, choose) }
            items(favStations, key = { "fav-" + it.id }) { station ->
                StationRow(station, station.id == currentId, true, { onPlay(station, favStations) }, { onFavorite(station.id) }, { onOfficial(station.id) }, far = landscape)
            }
        }
        if (catalog.genres.isEmpty() && favStations.isEmpty() && choose != null) item { FirstTitle("", choose) }
        if (catalog.genres.isEmpty()) item {
            Column(Modifier.padding(vertical = 12.dp)) {
                Text(
                    stringResource(
                        when {
                            sync.busy -> R.string.empty_country_loading
                            sync.error != null -> R.string.empty_country_failed
                            else -> R.string.empty_country
                        },
                    ),
                    color = Muted, fontFamily = FontFamily.Monospace, fontSize = 13.sp,
                )
                if (!sync.busy) Text(
                    stringResource(R.string.countries_update), color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                    modifier = Modifier.padding(top = 12.dp).clip(RoundedCornerShape(12.dp)).background(Panel2).clickable(onClick = onSync).padding(14.dp),
                )
            }
        }
        if (catalog.genres.isNotEmpty()) item { FirstTitle(T.GENRES, choose.takeIf { favStations.isEmpty() }) }
        val genres = catalog.genres.sortedBy { it.order }
        if (landscape) items(genres.chunked(GENRES_IN_ROW), key = { row -> row.first().id }) { row ->
            // a short last row keeps the width of the tiles and stands in the middle
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val tile = (maxWidth - TILE_GAP * (GENRES_IN_ROW - 1)) / GENRES_IN_ROW
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TILE_GAP, Alignment.CenterHorizontally)) {
                    for (genre in row) {
                        GenreTile(genre, catalog.stations.count { genre.id in it.genres }, Modifier.width(tile), centered = true) { onGenre(genre) }
                    }
                }
            }
        } else items(genres.chunked(2), key = { row -> row.first().id }) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (genre in row) {
                    GenreTile(
                        genre = genre,
                        count = catalog.stations.count { genre.id in it.genres },
                        modifier = Modifier.weight(1f),
                        onClick = { onGenre(genre) },
                    )
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** landscape: genre tiles in a row, and the gap between them */
private const val GENRES_IN_ROW = 3
private val TILE_GAP = 10.dp

@Composable
internal fun HomeHeader(
    onRecs: () -> Unit,
    onCar: () -> Unit,
    onSettings: () -> Unit,
    header: HeaderSkinUi = HeaderSkinUi(),
    onHeaderRotate: () -> Unit = {},
    /** a photo held in the header opens big (D-155) */
    onHeaderPhoto: (app.smradio.skins.LoadedPhoto) -> Unit = {},
) {
    // the photos change every hour: look again now and then while the screen is seen (asleep in the background)
    val onScreen = LocalOnScreen.current
    LaunchedEffect(header.skin) {
        while (header.skin != HeaderSkin.OFF) {
            onScreen.awaitOnScreen()
            onHeaderRotate()
            delay(ROTATE_CHECK_MS)
        }
    }
    // the first line (tagline left, clock and battery right: [WithClock]) is allowed into the camera cut-out band: the camera sits
    // in the middle and both texts stay at the sides; the title and the buttons start below the cut-out
    val band = topBandHeight()
    val photos = header.shown
    val art = header.skin != HeaderSkin.OFF && photos.isNotEmpty()
    Column(Modifier.fillMaxWidth()) {
        // tagline, clock and battery stand on one baseline: the segment font sits higher in its box than the
        // monospace one, so centring them put the clock above the line (D-126); always on the plain background (D-153)
        Row(Modifier.fillMaxWidth().padding(horizontal = CLOCK_SIDE).padding(top = CLOCK_TOP)) {
            HomeTagline(Modifier.weight(1f).alignByBaseline())
            ClockRoom(Modifier.alignByBaseline())
        }
        Spacer(Modifier.height(maxOf(band - 20.dp, 2.dp)))
        Box(Modifier.fillMaxWidth()) {
            // the collage fills the art band and reaches half-way down the buttons, which lie on its edge (D-153)
            if (art && header.skin == HeaderSkin.COLLAGE) HeaderCollage(photos, Modifier.matchParentSize().padding(bottom = COLLAGE_UNDER_BUTTONS), onOpen = onHeaderPhoto)
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                when {
                    !art -> Text("Santa Monica Radio", color = Sand, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                    // both looks are exactly as high, so the buttons never move when the look changes (D-153)
                    header.skin == HeaderSkin.POLAROID -> Row(Modifier.fillMaxWidth().height(ART_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
                        // the title in three lines on the left, the polaroids lie to the right of it
                        Text("Santa Monica\nRadio", color = Sand, fontSize = 30.sp, lineHeight = 32.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(0.45f))
                        HeaderPolaroids(photos, Modifier.weight(0.55f).height(ART_HEIGHT).padding(vertical = 4.dp), liked = header.liked, onOpen = onHeaderPhoto)
                    }
                    else -> Box(Modifier.fillMaxWidth().height(ART_HEIGHT)) {
                        Text("Santa Monica Radio", color = Sand, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                // three equal tiles, edge to edge: the same side margins as the lists below, the same gap as the country tabs
                Row(Modifier.fillMaxWidth().padding(top = if (art) 4.dp else 8.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((label, action) in listOf(T.RECORDINGS to onRecs, T.CAR to onCar, T.SETTINGS to onSettings)) {
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                // an opaque tile: the collage must not show through the buttons
                                .background(Bg)
                                .border(BorderStroke(1.dp, Line), RoundedCornerShape(10.dp))
                                .clickable(onClick = action)
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}

/** The tagline beside the camera: with big letters of the system it takes a smaller size, then goes without "/ LIVE". */
@Composable
private fun HomeTagline(modifier: Modifier) {
    val looks = listOf(T.TAGLINE, T.TAGLINE_SHORT).flatMap { text -> TAGLINE_SIZES.map { text to it } }
    val font = LocalTextStyle.current.merge(TextStyle(color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold))
    val measurer = rememberTextMeasurer()
    val cuts = cameraRects().map { HeaderFit.Cut(it.left, it.top, it.right, it.bottom) }
    SubcomposeLayout(modifier) { limits ->
        val sizes = looks.map { (text, size) -> measurer.measure(text, font.copy(fontSize = size), maxLines = 1, softWrap = false, density = this).size }
        val start = CLOCK_SIDE.roundToPx()
        val at = Tagline.look(
            sizes.map { it.width }, TAGLINE_SIZES.size, start, clock = start + limits.maxWidth, gap = 4.dp.roundToPx(), cuts = cuts,
            height = CLOCK_TOP.roundToPx() + sizes[0].height,
        )
        val line = subcompose(at) { Text(looks[at].first, style = font.copy(fontSize = looks[at].second), maxLines = 1, softWrap = false) }.first().measure(limits.copy(minWidth = 0, minHeight = 0))
        layout(limits.maxWidth, line.height, mapOf(FirstBaseline to line[FirstBaseline])) { line.placeRelative(0, 0) }
    }
}

private val TAGLINE_SIZES = listOf(12.sp, 11.sp, 10.sp, 9.sp)

/** the band of the photos: the polaroids with the three-line title, or the collage with the title on top */
private val ART_HEIGHT = 116.dp

/** the bottom padding of the button row and half a button: the collage ends in the middle of the buttons */
private val COLLAGE_UNDER_BUTTONS = 27.dp


/** how often the header checks whether the next photos are due (they change every hour) */
private const val ROTATE_CHECK_MS = 10 * 60 * 1000L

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
) {
    Column(Modifier.fillMaxSize()) {
        val addressed = LocalScreenPath.current != null
        if (!landscape || addressed) ScreenHeader(genre.nameRu, onBack, color = parseColor(genre.color))
        // another genre chosen in the line begins from its first station
        key(genre.id) { LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = if (landscape) 8.dp else 0.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (landscape && !addressed) item {
                Text(genre.nameRu, color = parseColor(genre.color), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            }
            items(stations, key = { it.id }) { station ->
                StationRow(station, station.id == currentId, station.id in favorites, { onPlay(station, stations) }, { onFavorite(station.id) }, { onOfficial(station.id) })
            }
        } }
    }
}

@Composable
fun RegionTabs(regions: List<Region>, selectedId: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier, textSize: TextUnit = 12.sp) {
    val tick = rememberChoiceTick()
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (r in regions) {
            val on = r.id == selectedId
            val shape = RoundedCornerShape(10.dp)
            Box(
                Modifier
                    .weight(if (r.id == "la") 1.4f else 1f)
                    .clip(shape)
                    .background(if (on) Lit else Panel2)
                    .border(BorderStroke(1.dp, if (on) Lit else Line), shape)
                    .clickable { tick(); onSelect(r.id) }
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                val la = r.id == "la"
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (la) CaliforniaFlag()
                    Text(
                        if (la) T.LOS_ANGELES else "${r.flag} ${r.nameRu.ifEmpty { r.name }}",
                        color = if (on) Bg else TextMain, fontWeight = FontWeight.Bold, fontSize = textSize, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = if (la) 6.dp else 4.dp, end = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(text, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
}

/**
 * The first heading under the countries; on the right of its line, in the same letters, the way to choose them. The line
 * is as high as the heading alone. Where both do not fit (big letters of the system) only the globe is left.
 */
@Composable
private fun FirstTitle(text: String, onCountries: (() -> Unit)?) {
    if (onCountries == null) return SectionTitle(text)
    val label = stringResource(R.string.home_countries)
    val say = stringResource(R.string.home_countries_say)
    val measurer = rememberTextMeasurer()
    val style = LocalTextStyle.current.merge(TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold))
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val globe = with(LocalDensity.current) { 12.sp.toDp() }
        val words = with(LocalDensity.current) { (measurer.measure(text, style, maxLines = 1).size.width + measurer.measure(label, style, maxLines = 1).size.width).toDp() }
        val fits = words + globe + LINK_GAP + TITLE_GAP <= maxWidth
        SectionTitle(text)
        Row(
            Modifier
                .align(Alignment.TopEnd)
                .reachingOut(LINK_REACH)
                .clickable(onClickLabel = say, onClick = onCountries)
                .clearAndSetSemantics {
                    contentDescription = say
                    role = Role.Button
                    onClick(say) { onCountries(); true }
                }
                .widthIn(min = 40.dp)
                .padding(vertical = LINK_REACH),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (fits) SectionTitle(label)
            // without the words its line keeps the height of the heading
            else SectionTitle("")
            Globe(Modifier.padding(start = LINK_GAP, top = 6.dp).size(globe))
        }
    }
}

/** Takes no more room in the layout than without [by] above and below, which reach into the empty gaps around the line. */
private fun Modifier.reachingOut(by: Dp): Modifier = layout { measurable, limits ->
    val px = by.roundToPx()
    val placed = measurable.measure(limits.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    layout(placed.width, (placed.height - 2 * px).coerceAtLeast(0)) { placed.place(0, -px) }
}

/** The outline of a globe in the colour of the headings. */
@Composable
private fun Globe(modifier: Modifier) {
    val color = Muted
    Canvas(modifier) {
        val line = Stroke(1.dp.toPx())
        val r = size.minDimension / 2 - line.width / 2
        drawCircle(color, r, style = line)
        // the middle meridian and the two parallels
        drawOval(color, Offset(center.x - r * 0.45f, center.y - r), Size(r * 0.9f, r * 2), style = line)
        drawLine(color, Offset(center.x - r, center.y), Offset(center.x + r, center.y), line.width)
    }
}

/** how far the tap reaches above and below the line: up to the countries and to the first station, not over them */
private val LINK_REACH = 10.dp
private val LINK_GAP = 6.dp
private val TITLE_GAP = 12.dp

@Composable
internal fun GenreTile(genre: Genre, count: Int, modifier: Modifier, centered: Boolean = false, onClick: () -> Unit) {
    val accent = parseColor(genre.color)
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Panel2)
            .border(BorderStroke(1.dp, Line), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .height(76.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(ACCENT_WIDTH).fillMaxSize().background(accent))
        Column(
            // centred in the whole tile: the same room on the right as the coloured edge takes on the left
            if (centered) Modifier.weight(1f).padding(start = 12.dp, end = 12.dp + ACCENT_WIDTH) else Modifier.padding(horizontal = 12.dp),
            horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
        ) {
            Text(
                genre.nameRu, color = TextMain, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                textAlign = if (centered) TextAlign.Center else null,
            )
            Text("$count ${T.STATIONS_SUFFIX}", color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
        }
    }
}

/** the coloured edge of a genre tile */
private val ACCENT_WIDTH = 5.dp

@Composable
internal fun StationRow(
    station: Station,
    isCurrent: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onFavorite: () -> Unit,
    onOfficial: () -> Unit,
    /** landscape home, read from afar: a bigger name in the middle of the row */
    far: Boolean = false,
) {
    val shape = RoundedCornerShape(14.dp)
    val borderColor = if (isCurrent) Lit.copy(alpha = 0.7f) else Line
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Panel2)
            .border(BorderStroke(1.dp, borderColor), shape)
            .clickable(onClick = if (station.playable) onClick else onOfficial)
            .padding(start = ROW_START, top = 10.dp, bottom = 10.dp, end = ROW_END),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val freq = station.frequency.replace(" FM", "").replace(" AM", " AM")
        SegmentNumber(freq, 16.sp, Modifier.width(FREQUENCY_WIDTH)) {
            Text(
                freq,
                color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 17.sp,
                modifier = Modifier.width(FREQUENCY_WIDTH), maxLines = 1,
            )
        }
        Column(
            // the left side is wider than the heart on the right: even them out, so the name is in the middle of the row
            if (far) Modifier.weight(1f).padding(end = ROW_START + FREQUENCY_WIDTH - HEART_SIZE - ROW_END - if (isCurrent) DOT_WIDTH else 0.dp) else Modifier.weight(1f),
            horizontalAlignment = if (far) Alignment.CenterHorizontally else Alignment.Start,
        ) {
            Text(station.name, color = TextMain, fontWeight = FontWeight.Bold, fontSize = if (far) 20.sp else 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (station.playable) (station.description ?: "") else T.NO_STREAM,
                color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (isCurrent) Text("●", color = Lit, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 6.dp))
        Box(Modifier.size(HEART_SIZE).clickable(onClick = onFavorite), contentAlignment = Alignment.Center) {
            Text(if (isFavorite) "♥" else "♡", color = if (isFavorite) Hot else Muted, fontSize = 22.sp)
        }
    }
}

/** [StationRow]: its side margins, the frequency, the "playing" dot and the heart */
private val ROW_START = 14.dp
private val ROW_END = 4.dp
private val FREQUENCY_WIDTH = 78.dp
private val DOT_WIDTH = 20.dp // about: the dot and its padding
private val HEART_SIZE = 48.dp
