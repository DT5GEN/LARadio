package app.smradio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.SavedLyrics
import app.smradio.lyrics.Song
import app.smradio.text.asString
import kotlinx.coroutines.delay

/**
 * "Song lyrics": texts starred on the lyrics page (search inside them by artist, title or words) and a search in
 * the whole LRCLIB database (e.g. other songs of an artist). A tap opens the text for reading.
 */
@Composable
fun SavedLyricsScreen(
    saved: List<SavedLyrics>,
    results: LyricsSearchState,
    landscape: Boolean,
    onSearch: (String) -> Unit,
    onOpenSaved: (SavedLyrics) -> Unit,
    onOpenHit: (app.smradio.lyrics.LyricsHit) -> Unit,
    isSaved: (Song) -> Boolean,
    onToggleSave: (Song, Lyrics) -> Unit,
    /** the star at a found text: this very one is wanted */
    onChoose: (Song, Lyrics) -> Unit,
    onBack: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(if (saved.isEmpty()) TAB_SEARCH else TAB_SAVED) }
    var chosen by rememberSaveable { mutableStateOf(SavedLyrics.Whose.OWN) }
    val own = saved.count { !it.auto }
    val recorded = saved.size - own
    // the choice is there only when there is something to choose from
    val whose = if (own == 0 || recorded == 0) SavedLyrics.Whose.ALL else chosen
    val typed = rememberTextFieldState()
    val query = typed.text.toString()
    // the database is asked when the user stops typing
    LaunchedEffect(query, tab) {
        if (tab == TAB_SEARCH) {
            delay(SEARCH_DELAY_MS)
            if (query.trim() != results.query.trim() || results.error != null) onSearch(query)
        }
    }
    Column(Modifier.fillMaxSize().background(Bg).then(if (landscape) Modifier.topInset() else Modifier).padding(horizontal = 16.dp)) {
        if (!landscape) ScreenHeader(stringResource(R.string.saved_lyrics_title), onBack, Modifier.overMargins(16.dp))
        else Text(stringResource(R.string.saved_lyrics_title), color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        // where the texts come from: said once here instead of on every lyrics page
        Text(stringResource(R.string.lyrics_source), color = Muted.copy(alpha = 0.7f), fontFamily = FontFamily.Monospace, fontSize = 10.sp)
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(stringResource(R.string.saved_lyrics_tab_saved, saved.size), tab == TAB_SAVED, Star) { tab = TAB_SAVED }
            FilterChip(stringResource(R.string.saved_lyrics_tab_search), tab == TAB_SEARCH, Lit) { tab = TAB_SEARCH }
        }
        if (tab == TAB_SAVED && own > 0 && recorded > 0) FlowRow(
            Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilterChip(stringResource(R.string.saved_lyrics_own, own), whose == SavedLyrics.Whose.OWN, Star) { chosen = SavedLyrics.Whose.OWN }
            FilterChip(stringResource(R.string.saved_lyrics_recorded, recorded), whose == SavedLyrics.Whose.RECORDED, Sand) { chosen = SavedLyrics.Whose.RECORDED }
            FilterChip(stringResource(R.string.saved_lyrics_all), whose == SavedLyrics.Whose.ALL, Lit) { chosen = SavedLyrics.Whose.ALL }
        }
        RetroField(typed, stringResource(R.string.saved_lyrics_query), Modifier.fillMaxWidth().padding(top = 8.dp))
        if (tab == TAB_SAVED) {
            val shown = remember(saved, query, whose) { SavedLyrics.filter(saved, query, whose) }
            when {
                saved.isEmpty() -> Hint(stringResource(R.string.saved_lyrics_empty))
                shown.isEmpty() -> Hint(stringResource(R.string.saved_lyrics_nothing))
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(shown, key = { it.key }) { s ->
                    SongRow(s.song, if (s.auto) stringResource(R.string.saved_lyrics_of_recording) else null, s.lines.isNotEmpty(), starred = !s.auto, onStar = { onToggleSave(s.song, s.lyrics) }) { onOpenSaved(s) }
                }
            }
        } else {
            when {
                results.loading -> Hint(stringResource(R.string.lyrics_loading))
                results.error != null -> Hint(stringResource(R.string.saved_lyrics_search_error, results.error.asString()))
                query.trim().length < 2 -> Hint(stringResource(R.string.saved_lyrics_search_hint))
                results.hits.isEmpty() && results.query.isNotBlank() -> Hint(stringResource(R.string.saved_lyrics_nothing))
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(results.hits) { h ->
                    SongRow(h.song, h.album, h.lyrics.lines.isNotEmpty(), starred = isSaved(h.song), onStar = { onChoose(h.song, h.lyrics) }) { onOpenHit(h) }
                }
            }
        }
        Text(
            stringResource(R.string.lyrics_source), color = Muted.copy(alpha = 0.6f), fontFamily = FontFamily.Monospace, fontSize = 10.sp,
            modifier = Modifier.padding(bottom = 6.dp),
        )
    }
}

/** A song in the list: title, artist · album · length · whether its lines are timed; the star on the right. */
@Composable
private fun SongRow(song: Song, album: String?, synced: Boolean, starred: Boolean, onStar: () -> Unit, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel2).clickable(onClick = onOpen).padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(song.title, color = TextMain, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val length = song.durationSec?.let { "%d:%02d".format(it / 60, it % 60) }
            val kind = stringResource(if (synced) R.string.saved_lyrics_synced else R.string.saved_lyrics_plain)
            Text(
                listOfNotNull(song.artist, album, length, kind).joinToString(" · "),
                color = Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            if (starred) "★" else "☆", color = Star, fontSize = 22.sp,
            modifier = Modifier.clickable(onClick = onStar).padding(horizontal = 14.dp, vertical = 12.dp),
        )
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 10.dp))
}

private const val TAB_SAVED = 0
private const val TAB_SEARCH = 1
private const val SEARCH_DELAY_MS = 600L
