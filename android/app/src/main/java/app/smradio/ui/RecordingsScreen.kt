package app.smradio.ui

import app.smradio.text.language
import app.smradio.text.genreName
import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fitInside
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.WindowInsetsRulers
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.data.Genre
import app.smradio.debug.DebugLog
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.RecSearch
import app.smradio.playback.rec.Recording
import app.smradio.text.asString
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Saved songs. Filter by genre and by station (tags set when the song was recorded), tap to play.
 */
@Composable
fun RecordingsScreen(
    recs: List<Recording>,
    genres: List<Genre>,
    play: RecPlayState,
    showPlayer: Boolean = true,
    landscape: Boolean,
    onBack: () -> Unit,
    onPlay: (Recording, List<Recording>) -> Unit,
    onToggle: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Float) -> Unit,
    onDelete: (Recording) -> Unit,
    onSchedule: (() -> Unit)?,
    onLyrics: (() -> Unit)? = null,
    /** saved songs in a random order (D-126); null hides the switch */
    shuffle: Boolean = false,
    onShuffle: ((Boolean) -> Unit)? = null,
    /** what is looked for (null: the search is closed); [onSearch] null hides the magnifier */
    search: String? = null,
    onSearch: ((String?) -> Unit)? = null,
    /** the words of the songs by recording id, for the search */
    words: Map<String, String> = emptyMap(),
) {
    val searching = search != null && onSearch != null
    var genreFilter by rememberTurnSaved<String?>("recordings.genre") { null }
    var stationFilter by rememberTurnSaved<String?>("recordings.station") { null }
    var toDelete by remember { mutableStateOf<Recording?>(null) }
    var selected by rememberTurnSaved("recordings.selected", listSaver({ it.toList() }, { it.toSet() })) { emptySet<String>() }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val sel = selected.filter { id -> recs.any { it.id == id } }.toSet()
    val selecting = sel.isNotEmpty()
    // before the one below: while something is chosen, back ends the choice first
    androidx.activity.compose.BackHandler(enabled = searching) { onSearch?.invoke(null) }
    androidx.activity.compose.BackHandler(enabled = selecting) { selected = emptySet() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val preparing = stringResource(R.string.share_preparing)
    val sendOne = LocalSendSong.current
    // one recording has a choice: whole, a piece, a video; several go whole at once
    val doShare: (List<Recording>) -> Unit = doShare@{ list ->
        if (list.size == 1 && sendOne != null) return@doShare sendOne(list[0])
        if (RecShare.needsRepack(list)) android.widget.Toast.makeText(ctx, preparing, android.widget.Toast.LENGTH_SHORT).show()
        scope.launch {
            RecShare.share(ctx, list)?.let { android.widget.Toast.makeText(ctx, it, android.widget.Toast.LENGTH_LONG).show() }
        }
    }

    val genreIds = recs.flatMap { it.genres }.toSet()
    val genreChips = genres.filter { it.id in genreIds }.sortedBy { it.order }
    val stationChips = recs.map { it.stationName }.filter { it.isNotEmpty() }.distinct().sorted()
    // a filter whose recordings were all deleted must not leave an empty screen
    val gf = genreFilter?.takeIf { it in genreIds }
    val sf = stationFilter?.takeIf { it in stationChips }
    // the search looks through everything, whatever genre and station are chosen
    val shown = if (searching) remember(recs, search, words) { RecSearch.filter(recs, search.orEmpty(), { words[it.id] }) { listOf(it.artist, it.title) } }
    else recs.filter { (gf == null || gf in it.genres) && (sf == null || it.stationName == sf) }
    val genreName = genres.associate { it.id to genreName(it) }

    Column(Modifier.fillMaxSize().background(Bg).then(if (searching) Modifier.fitInside(WindowInsetsRulers.Ime.current) else Modifier)) {
        val chosen = stringResource(R.string.recs_selected, sel.size)
        val chosenActions: @Composable () -> Unit = {
            FilterChip(stringResource(R.string.recs_select_all), false, Sand) { selected = shown.map { it.id }.toSet() }
            FilterChip(stringResource(R.string.recs_share), true, Lit) { doShare(recs.filter { it.id in sel }) }
        }
        val listActions: @Composable () -> Unit = {
            if (onShuffle != null) FilterChip(stringResource(R.string.recs_shuffle), shuffle, Lit) { onShuffle(!shuffle) }
            if (onLyrics != null) FilterChip(stringResource(R.string.recs_lyrics), false, Star, onLyrics)
            if (onSchedule != null) FilterChip(stringResource(R.string.recs_schedule), false, Sand, onSchedule)
        }
        // on the side the buttons stand in the line of the address, and typing leaves no room for it
        val addressed = landscape && LocalScreenPath.current != null
        when {
            !landscape || addressed && (selecting || !searching) -> {
                // choosing takes the same line, so the list does not move under the finger
                if (selecting) ScreenHeader(
                    chosen, onBack,
                    start = {
                        Box(Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).clickable { selected = emptySet() }, contentAlignment = Alignment.Center) {
                            Text("✕", color = Sand, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    },
                    end = { Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { chosenActions() } },
                ) else ScreenHeader(
                    stringResource(R.string.recs_title), onBack,
                    end = {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${shown.size}", color = Muted, fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                            if (addressed) listActions()
                        }
                    },
                )
                if (!addressed && !searching && (onShuffle != null || onLyrics != null || onSchedule != null)) ChipRow(gap = 2.dp) { listActions() }
            }
            selecting -> Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(chosen, color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                chosenActions()
                FilterChip("✕", false, Muted) { selected = emptySet() }
                endWithClock(null)?.invoke()
            }
            // the keyboard leaves little room in landscape: it all goes to what is found
            searching -> Unit
            else -> FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.Bottom,
            ) {
                // the gap to the buttons is on the title's side, so the buttons moved under it start where it starts
                Row(Modifier.padding(end = 10.dp), verticalAlignment = Alignment.Bottom) {
                    Text(stringResource(R.string.recs_title), color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                    Spacer(Modifier.padding(start = 10.dp))
                    Text("${shown.size}", color = Muted, fontFamily = FontFamily.Monospace, fontSize = 14.sp, modifier = Modifier.padding(bottom = 4.dp))
                }
                // when the title leaves too little room the buttons go whole to the next line instead of being squeezed
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    listActions()
                    endWithClock(null)?.let { clock -> Box(Modifier.padding(start = 10.dp, top = 8.dp)) { clock() } }
                }
            }
        }

        if (recs.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.recs_empty),
                    color = Muted, fontFamily = FontFamily.Monospace, fontSize = 14.sp,
                )
            }
        } else {
            if (!searching && genreChips.isNotEmpty()) {
                ChipRow(gap = if (landscape) 4.dp else 2.dp) {
                    FilterChip(stringResource(R.string.recs_all_genres), gf == null, Lit) { genreFilter = null }
                    for (g in genreChips) FilterChip(genreName(g), gf == g.id, parseColor(g.color)) { genreFilter = if (gf == g.id) null else g.id }
                }
            }
            if (!searching && stationChips.isNotEmpty()) {
                ChipRow(gap = if (landscape) 4.dp else 2.dp) {
                    FilterChip(stringResource(R.string.recs_all_stations), sf == null, Lit) { stationFilter = null }
                    for (s in stationChips) FilterChip(s, sf == s, Sand) { stationFilter = if (sf == s) null else s }
                }
            }
            // the list follows the song that plays: second from the top, the one before it visible above (D-126);
            // also brings it back into view after a rotation
            val listState = androidx.compose.foundation.lazy.rememberLazyListState()
            val playingIndex = shown.indexOfFirst { it.id == play.id }
            androidx.compose.runtime.LaunchedEffect(play.id, playingIndex >= 0, searching) {
                if (searching) return@LaunchedEffect
                val target = ListFollow.firstVisibleOrNull(playingIndex) ?: return@LaunchedEffect
                if (ListFollow.jumps(listState.firstVisibleItemIndex, target)) listState.scrollToItem(target)
                else listState.animateScrollToItem(target)
                // a slide can stop short (estimated item heights, a touch): make sure the song is really on screen
                var seen = listState.layoutInfo.visibleItemsInfo.map { it.index }
                if (playingIndex !in seen) {
                    listState.scrollToItem(target)
                    seen = listState.layoutInfo.visibleItemsInfo.map { it.index }
                }
                DebugLog.i("UI", "записи: список к ${playingIndex + 1}-й из ${shown.size}, видно ${seen.firstOrNull()?.plus(1)}–${seen.lastOrNull()?.plus(1)}")
            }
            // the results start from the first one with every letter
            androidx.compose.runtime.LaunchedEffect(search) { if (searching) listState.scrollToItem(0) }
            val lens = onSearch != null && !searching && !selecting
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    Modifier.fillMaxSize().testTag("rec-list"),
                    state = listState,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = if (lens) LENS + LENS_GAP * 2 else 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(shown, key = { it.id }) { r ->
                        RecordingRow(
                            r, genreName, r.id == play.id,
                            selecting = selecting,
                            selected = r.id in sel,
                            onClick = { if (selecting) selected = if (r.id in sel) sel - r.id else sel + r.id else { keyboard?.hide(); focus.clearFocus(); onPlay(r, if (searching) recs else shown) } },
                            onLongClick = { selected = if (r.id in sel) sel - r.id else sel + r.id },
                            onShare = { doShare(listOf(r)) },
                            onDelete = { toDelete = r },
                        )
                    }
                }
                if (searching && shown.isEmpty()) Text(
                    stringResource(R.string.recs_search_nothing, search.orEmpty().trim()),
                    color = Muted, fontFamily = FontFamily.Monospace, fontSize = 14.sp, modifier = Modifier.padding(24.dp),
                )
                if (lens) SearchLens(Modifier.align(Alignment.BottomEnd).padding(LENS_GAP)) { onSearch?.invoke("") }
            }
            // the field leaves as a picture of itself: it is gone at once for the keyboard and does not flash its hint
            CapturedAnimatedVisibility(searching, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                SearchField(search.orEmpty(), onSearch ?: {})
            }
        }

        if (showPlayer && play.id != null) {
            val cur = recs.find { it.id == play.id }
            Column(Modifier.fillMaxWidth().background(Panel).padding(horizontal = 14.dp, vertical = 8.dp)) {
                Text(
                    cur?.let { (it.artist?.let { a -> "$a — " } ?: "") + it.title } ?: "",
                    color = TextMain, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (play.error != null) {
                    Text(play.error.asString(), color = Color(0xFFE0A030), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(clock(play.posMs / 1000), color = Lit, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    ProgressBar(
                        if (play.durMs > 0) play.posMs.toFloat() / play.durMs else 0f, onSeek,
                        Modifier.weight(1f).padding(horizontal = 10.dp),
                    )
                    Text(clock(play.durMs / 1000), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    PlayerButton(PlayerIcon.PREVIOUS, onPrev)
                    PlayerButton(if (play.playing) PlayerIcon.PAUSE else PlayerIcon.PLAY, onToggle, big = true)
                    PlayerButton(PlayerIcon.NEXT, onNext)
                }
            }
        }
    }

    toDelete?.let { r ->
        RetroDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.recs_delete_title), color = TextMain) },
            text = { Text((r.artist?.let { "$it — " } ?: "") + r.title, color = Muted) },
            confirmButton = {
                Text(
                    stringResource(R.string.delete), color = ErrorRed, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { onDelete(r); toDelete = null }.padding(12.dp),
                )
            },
            dismissButton = {
                Text(stringResource(R.string.cancel), color = Sand, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { toDelete = null }.padding(12.dp))
            },
        )
    }
}

@Composable
private fun ChipRow(gap: Dp, content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = gap),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
internal fun FilterChip(text: String, selected: Boolean, accent: Color, onClick: () -> Unit) = FilterChip(text, selected, accent, onClick, dim = null)

@Composable
internal fun FilterChip(text: String, selected: Boolean, accent: Color, onClick: () -> Unit, /** it is dim, and why */ dim: String?) {
    val shape = RoundedCornerShape(16.dp)
    Text(
        text, color = if (selected) Bg else accent, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1,
        modifier = (if (dim == null) Modifier else Modifier.alpha(0.4f).semantics { stateDescription = dim })
            .clip(shape)
            .background(if (selected) accent else Color.Transparent)
            .border(BorderStroke(1.dp, accent.copy(alpha = if (selected) 1f else 0.5f)), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

@Composable
private fun RecordingRow(
    r: Recording,
    genreName: Map<String, String>,
    active: Boolean,
    selecting: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    // the list is redrawn while a recording plays: new callbacks must not break off a press that has begun
    val click by rememberUpdatedState(onClick)
    val longClick by rememberUpdatedState(onLongClick)
    val shape = RoundedCornerShape(12.dp)
    val locale = language().locale
    val date = remember(r.timeMs, locale) { SimpleDateFormat("d MMM HH:mm", locale).format(Date(r.timeMs)) }
    val tags = listOf(
        if (r.gappy) stringResource(R.string.recs_tag_gappy) else null,
        if (r.kind == "show") stringResource(R.string.recs_tag_air) else null,
        r.stationName.takeIf { it.isNotEmpty() },
        r.genres.mapNotNull { genreName[it] }.take(2).joinToString(", ").takeIf { it.isNotEmpty() },
        date,
        clock(r.durationSec).let { if (r.partial) "~$it" else it },
        if (r.broken) stringResource(R.string.recs_tag_broken) else null,
    ).filterNotNull().joinToString(" · ")
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) Dim else if (active) Dim else Panel2)
            .border(BorderStroke(1.dp, if (selected) Lit else Color.Transparent), shape)
            .pointerInput(Unit) { detectTapGestures(onTap = { click() }, onLongPress = { longClick() }) }
            .padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            Text(if (selected) "☑" else "☐", color = if (selected) Lit else Muted, fontSize = 22.sp, modifier = Modifier.padding(end = 10.dp))
        }
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(r.title, color = if (active) Lit else TextMain, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (r.artist != null) Text(r.artist, color = Sand, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(tags, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (!selecting) {
            // share and delete sit apart so that one cannot be hit instead of the other
            Text(
                "⇪", color = Lit, fontSize = 20.sp,
                modifier = Modifier.clickable(onClick = onShare).padding(horizontal = 14.dp, vertical = 16.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                "✕", color = Muted, fontSize = 18.sp,
                modifier = Modifier.clickable(onClick = onDelete).padding(horizontal = 14.dp, vertical = 18.dp),
            )
        }
    }
}

@Composable
internal fun ProgressBar(fraction: Float, onSeek: (Float) -> Unit, modifier: Modifier = Modifier) {
    var width by remember { mutableIntStateOf(1) }
    Box(
        modifier
            .height(28.dp)
            .pointerInput(Unit) {
                detectTapGestures { onSeek((it.x / width).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ -> onSeek((change.position.x / width).coerceIn(0f, 1f)) }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Line)
                .onSizeChanged { width = it.width.coerceAtLeast(1) },
        ) {
            Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(Lit))
        }
    }
}
