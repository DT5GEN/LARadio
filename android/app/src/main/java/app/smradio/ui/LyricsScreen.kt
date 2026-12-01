package app.smradio.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.lyrics.LrcLine
import app.smradio.lyrics.LyricsSync
import app.smradio.text.asString
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Lyrics of the song that plays, the current line lit (docs: D-060). [position] is how far into the song the
 * listener is, null when unknown (the song began before the station was opened). Scrolling by hand stops
 * following the song for a few seconds.
 */
@Composable
fun LyricsScreen(
    state: LyricsState,
    offsetMs: Long,
    position: () -> Long?,
    landscape: Boolean,
    onShift: (Long) -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    val currentPosition by rememberUpdatedState(position)
    var pos by remember { mutableStateOf<Long?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            pos = currentPosition()
            now = System.currentTimeMillis()
            delay(TICK_MS)
        }
    }

    Column(Modifier.fillMaxSize().topInset().padding(horizontal = 16.dp)) {
        if (!landscape) {
            Text(
                T.BACK_CAPS, color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier.clickable(onClick = onBack).padding(vertical = 12.dp, horizontal = 4.dp),
            )
        }
        Text(stringResource(R.string.lyrics_title), color = TextMain, fontSize = if (landscape) 22.sp else 28.sp, fontWeight = FontWeight.ExtraBold)
        state.song?.let {
            Text(
                "${it.artist} — ${it.title}", color = Sand, fontFamily = FontFamily.Monospace, fontSize = 13.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
            )
        }
        val lyrics = state.lyrics
        val lines = lyrics?.lines.orEmpty()
        Column(Modifier.weight(1f).fillMaxWidth().padding(top = 10.dp)) {
            when {
                state.song == null -> Note(stringResource(R.string.lyrics_no_song))
                state.loading -> Note(stringResource(R.string.lyrics_loading))
                state.error != null -> {
                    Note(stringResource(R.string.lyrics_error, state.error.asString()))
                    FilterChip(stringResource(R.string.lyrics_retry), false, Sand, onRetry)
                }
                state.notFound -> Note(stringResource(R.string.lyrics_not_found))
                lyrics == null -> Unit
                lyrics?.instrumental == true -> Note(stringResource(R.string.lyrics_instrumental))
                lines.isEmpty() -> {
                    Note(stringResource(R.string.lyrics_plain_only))
                    Text(
                        lyrics?.plain.orEmpty(), color = TextMain, fontSize = 16.sp, lineHeight = 24.sp,
                        modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp),
                    )
                }
                else -> {
                    if (pos == null) Note(stringResource(R.string.lyrics_no_position))
                    SyncedLines(lines, pos?.let { it + offsetMs }, now, Modifier.weight(1f))
                }
            }
        }
        if (lines.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                FilterChip(stringResource(R.string.lyrics_later), false, Sand) { onShift(-SHIFT_STEP_MS) }
                Text(
                    stringResource(R.string.lyrics_shift, String.format(Locale.US, "%+.1f", offsetMs / 1000.0)),
                    color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp),
                )
                FilterChip(stringResource(R.string.lyrics_earlier), false, Sand) { onShift(SHIFT_STEP_MS) }
            }
        }
        Text(
            stringResource(R.string.lyrics_source), color = Muted.copy(alpha = 0.6f), fontFamily = FontFamily.Monospace, fontSize = 10.sp,
            modifier = Modifier.padding(bottom = 6.dp),
        )
    }
}

/** The lines, the current one large and lit, its neighbours bright, the rest dim. [positionMs] null = no highlight. */
@Composable
private fun SyncedLines(lines: List<LrcLine>, positionMs: Long?, now: Long, modifier: Modifier) {
    val current = positionMs?.let { LyricsSync.indexAt(lines, it) } ?: -1
    val listState = rememberLazyListState()
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    var touchedAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(dragged) { if (dragged) touchedAt = System.currentTimeMillis() }
    val following = !dragged && now - touchedAt > PAUSE_AFTER_TOUCH_MS
    LaunchedEffect(current, following) {
        // keep two lines of context above the current one
        if (following && current >= 0) listState.animateScrollToItem((current - 2).coerceAtLeast(0))
    }
    LazyColumn(modifier.fillMaxWidth(), state = listState, contentPadding = PaddingValues(vertical = 8.dp)) {
        itemsIndexed(lines) { i, line ->
            val near = current >= 0 && kotlin.math.abs(i - current) <= 2
            Text(
                line.text.ifEmpty { "♪" },
                color = when {
                    i == current -> Lit
                    near -> TextMain
                    current < 0 -> TextMain
                    else -> Muted
                },
                fontSize = if (i == current) 21.sp else 17.sp,
                lineHeight = if (i == current) 28.sp else 24.sp,
                fontWeight = if (i == current) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(bottom = 8.dp))
}

private const val TICK_MS = 200L
private const val SHIFT_STEP_MS = 500L
private const val PAUSE_AFTER_TOUCH_MS = 5_000L
