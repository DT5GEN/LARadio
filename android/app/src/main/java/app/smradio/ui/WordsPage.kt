package app.smradio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.clip.ClipProblem
import app.smradio.playback.rec.Recording
import app.smradio.lyrics.Lyrics
import kotlinx.coroutines.delay

/** What is done on the page of the words; [place]: where in the recording it is, in ms. */
internal class WordsActions(val place: () -> Long, val play: () -> Unit, val seek: (Long) -> Unit, val back: () -> Unit)

/** The recording whose text is put right. */
internal class WordsUi(val rec: Recording, val words: RecText?, val playing: Boolean, val problem: ClipProblem?) { val songMs: Long get() = rec.durationSec * 1000L }

internal val SendUi.page: WordsUi get() = WordsUi(rec, words, playing, problem)

/** The pages of the window "send" that take the whole screen: the text put right, a text looked for (D-255). */
@Composable
internal fun SendPages(ui: SendUi, vm: SendViewModel, listen: ListenViewModel, texts: SavedLyricsViewModel) =
    TextPages(ui.page, sync = ui.step == SendUi.Step.SYNC, find = ui.step == SendUi.Step.FIND, remember(vm) { WordsActions(vm::placeMs, vm::syncPlay, vm::seek, vm::back) }, vm::refresh, listen, texts)

/** The same pages for the window "send" and for what has been filmed; [refresh]: the text or its place is another one. */
@Composable
internal fun TextPages(ui: WordsUi, sync: Boolean, find: Boolean, actions: WordsActions, refresh: () -> Unit, listen: ListenViewModel, texts: SavedLyricsViewModel) {
    val saved by texts.saved.collectAsState()
    val offsets by listen.offsets.collectAsState()
    // the words are shown by the text and the place that are kept now
    LaunchedEffect(saved, offsets) { refresh() }
    if (sync) {
        var at by remember { mutableLongStateOf(actions.place()) }
        LaunchedEffect(Unit) { while (true) { at = actions.place(); delay(BAR_MS) } }
        WordsPage(ui, at, actions, offsets[ui.rec.id] ?: 0, { listen.shift(ui.rec.id, it) }, { listen.set(ui.rec.id, it) }, isLandscape())
    }
    if (find) Over(actions.back) {
        val results by texts.results.collectAsState()
        val song = ui.words?.song
        // whatever its name in the database is, the text is for the song of this recording
        val take = { lyrics: Lyrics -> if (song != null) texts.choose(song, lyrics); actions.back() }
        SavedLyricsScreen(
            saved = saved, results = results, landscape = isLandscape(), onSearch = texts::search,
            onOpenSaved = { take(it.lyrics) }, onOpenHit = { take(it.lyrics) },
            isSaved = { texts.isSaved(it, saved) }, onToggleSave = texts::toggleSave, onChoose = { _, lyrics -> take(lyrics) },
            onBack = actions.back, wanted = song?.let { "${it.artist} ${it.title}" },
        )
    }
}

/** The usual page of the lyrics for this very recording, which is heard meanwhile. */
@Composable
internal fun WordsPage(ui: WordsUi, atMs: Long, actions: WordsActions, offsetMs: Long, onShift: (Long) -> Unit, onSetOffset: (Long) -> Unit, landscape: Boolean) = Over(actions.back) {
    // the search the recording was found by would bring its keyboard back over the text
    val focus = LocalFocusManager.current
    LaunchedEffect(Unit) { focus.clearFocus() }
    Box(Modifier.weight(1f)) {
        LyricsScreen(
            state = LyricsState(song = ui.words?.song, lyrics = ui.words?.lyrics, loading = ui.words == null),
            offsetMs = offsetMs, position = actions.place, playing = { ui.playing }, landscape = landscape,
            onShift = onShift, onSetOffset = onSetOffset, onRetry = {}, onBack = actions.back,
            backTo = stringResource(R.string.send_back_to_video),
        )
    }
    ui.problem?.let { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Said(stringResource(wordsOf(it)), warn = true) } }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        PlayerButton(if (ui.playing) PlayerIcon.PAUSE else PlayerIcon.PLAY, actions.play, big = true)
        Column(Modifier.weight(1f)) {
            Text(recordingLabel(ui.rec), color = Sand, fontFamily = FontFamily.Monospace, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            ProgressBar(atMs.toFloat() / ui.songMs.coerceAtLeast(1), { actions.seek((it * ui.songMs).toLong()) }, Modifier.fillMaxWidth())
        }
        Text("${timeOf(atMs)} / ${timeOf(ui.songMs)}", color = TextMain, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
    }
}

/** Over the whole app: what is under it gets no touches. */
@Composable
internal fun Over(back: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    BackHandler(onBack = back)
    val safe = WindowInsets.navigationBars.union(WindowInsets.displayCutout)
    Column(Modifier.fillMaxSize().background(Bg).keepTaps().windowInsetsPadding(safe.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)), content = content)
}

private const val BAR_MS = 200L
