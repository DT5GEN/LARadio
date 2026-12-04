package app.smradio.ui

import androidx.core.content.edit
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.ai.SongPrompts
import app.smradio.lyrics.LrcLine
import app.smradio.lyrics.LyricsSync
import app.smradio.lyrics.ParagraphClip
import app.smradio.lyrics.Paragraphs
import app.smradio.lyrics.SmoothClock
import app.smradio.text.asString
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * Lyrics of the song that plays, the current line lit (docs: D-060, D-086). A page over the current screen:
 * dragging its top strip down (not the text, which scrolls the lines) or "˅" or the back gesture closes it.
 * [position] is how far into the song the listener is, null when unknown (the song began before the station was
 * opened); it is smoothed ([SmoothClock]) so the lit line does not hop. A tap on the line being sung sets the
 * timing exactly (with an unknown position it starts a clock from that line). Scrolling by hand stops following
 * for a few seconds. With "Аа ПЕРЕВОД" on, a tap on a paragraph shows its translation and the next tap the original
 * ([TranslationViewModel]); in the reader the translation mode is on from the start.
 */
@Composable
fun LyricsScreen(
    state: LyricsState,
    offsetMs: Long,
    position: () -> Long?,
    playing: () -> Boolean,
    landscape: Boolean,
    onShift: (Long) -> Unit,
    onSetOffset: (Long) -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    /** a text opened for reading: no song position, no timing controls */
    reader: Boolean = false,
    /** the reader: the saved recording of this song ("POWER 106 · 01.12") to play paragraphs from; null hides it */
    listenFrom: String? = null,
    listenDurationMs: Long? = null,
    onPlayClip: (ParagraphClip.Range) -> Unit = {},
    /** "the meaning of the song" / "the detailed analysis"; null: no AI service connected, no buttons */
    notes: NoteState? = null,
    onNote: (SongPrompts.Kind) -> Unit = {},
    onNoteAgain: () -> Unit = {},
    onNoteClose: () -> Unit = {},
    /** the page shows this song: light the buttons of its kept answers */
    onNotesSeen: () -> Unit = {},
    /** star state; null hides the star (nothing to save yet) */
    saved: Boolean? = null,
    onToggleSave: () -> Unit = {},
    /** translation by paragraph; null hides it */
    translation: TranslationState? = null,
    onBindParagraphs: (songKey: String, paragraphs: List<String>) -> Unit = { _, _ -> },
    onToggleParagraph: (Int) -> Unit = {},
    onTranslateAll: () -> Unit = {},
    onLanguage: (String) -> Unit = {},
    /** "✦ ИИ" translation is offered (an AI service is connected) */
    aiTranslate: Boolean = false,
    onEngine: (String) -> Unit = {},
    onHintShown: () -> Unit = {},
) {
    val currentPosition by rememberUpdatedState(position)
    val isPlaying by rememberUpdatedState(playing)
    val clock = remember { SmoothClock() }
    var pos by remember { mutableStateOf<Long?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // the song began before we connected: a tap on the sung line starts a clock from it (line time, tap moment)
    var manual by remember(state.song) { mutableStateOf<Pair<Long, Long>?>(null) }
    // taps translate paragraphs instead of setting the timing (on from the start in the reader)
    var translateMode by rememberSaveable(reader) { mutableStateOf(reader) }
    // the reader with a recording: taps play paragraphs from it, a hold on the sung line sets the offset
    var listenMode by rememberSaveable { mutableStateOf(false) }
    // the reader with a recording of the song, or the page of a saved recording that plays now
    val canListen = listenFrom != null && state.lyrics?.lines?.isNotEmpty() == true
    val listening = canListen && listenMode
    val noteOpen = notes?.kind != null
    // back closes the answer first, then the lyrics
    BackHandler(enabled = noteOpen) { onNoteClose() }
    // an answer belongs to its song: another song closes it
    val noteSong = state.song
    var lastSong by remember { mutableStateOf(noteSong) }
    LaunchedEffect(noteSong) {
        if (noteSong != lastSong) { lastSong = noteSong; if (noteOpen) onNoteClose() }
    }
    // the song plays: only then the text follows it (on pause or while translating the reader scrolls freely)
    var playingNow by remember { mutableStateOf(false) }
    val onScreen = LocalOnScreen.current
    LaunchedEffect(Unit) {
        while (true) {
            onScreen.awaitOnScreen()
            now = System.currentTimeMillis()
            val p = isPlaying()
            playingNow = p
            pos = clock.update(currentPosition(), now, p)
            delay(TICK_MS)
        }
    }

    var drag by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val shownDrag by animateFloatAsState(drag, if (dragging) snap() else spring(), label = "lyrics-drag")
    val closeAt = with(LocalDensity.current) { CLOSE_DRAG.toPx() }
    Column(
        Modifier
            .fillMaxSize()
            .offset { IntOffset(0, shownDrag.roundToInt()) }
            .background(Bg)
            .topInset()
            .padding(horizontal = 16.dp),
    ) {
        // the title row: drag down to close; the star belongs to the title, the controls are at the bottom
        Row(
            Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragStart = { dragging = true },
                        onVerticalDrag = { change, dy -> change.consume(); drag = (drag + dy).coerceAtLeast(0f) },
                        onDragEnd = { dragging = false; if (drag > closeAt) onBack() else drag = 0f },
                        onDragCancel = { dragging = false; drag = 0f },
                    )
                }
                .padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (saved != null) {
                Text(
                    if (saved) "★" else "☆", color = Star, fontSize = 26.sp,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onToggleSave).padding(end = 8.dp),
                )
            }
            Text(
                stringResource(R.string.lyrics_title), color = TextMain, fontSize = if (landscape) 22.sp else 28.sp, fontWeight = FontWeight.ExtraBold,
                maxLines = 1, modifier = Modifier.weight(1f),
            )
            Text(
                stringResource(R.string.lyrics_close), color = Sand, fontWeight = FontWeight.Bold, fontSize = 20.sp,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onBack).padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        state.song?.let {
            // one line that scrolls like the station line in the player
            MarqueeText(
                "${it.artist} — ${it.title}", Sand, 13.sp,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp), fontFamily = FontFamily.Monospace,
            )
        }
        val noteLang = translation?.language ?: "ru"
        if (notes != null) LaunchedEffect(state.song, noteLang) { if (state.song != null) onNotesSeen() }
        val songNow = state.song
        if (notes != null && songNow != null && !noteOpen) {
            val song = songNow
            fun gem(kind: SongPrompts.Kind): Gem {
                val key = SongNotesViewModel.keyOf(kind, song, noteLang)
                return when {
                    key in notes.pending -> Gem.BUSY
                    key in notes.failed -> Gem.FAILED
                    key in notes.ready -> Gem.READY
                    else -> Gem.IDLE
                }
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NoteButton(stringResource(R.string.ai_gist), gem(SongPrompts.Kind.GIST), Ruby) { onNote(SongPrompts.Kind.GIST) }
                NoteButton(stringResource(R.string.ai_deep), gem(SongPrompts.Kind.DEEP), Lit) { onNote(SongPrompts.Kind.DEEP) }
            }
        }
        val lyrics = state.lyrics
        val lines = lyrics?.lines.orEmpty()
        // text without timing is shown line by line too, so its paragraphs can be translated by a tap
        val textLines = remember(lyrics) { if (lines.isNotEmpty()) lines else lyrics?.plain?.lines()?.map { LrcLine(0, it.trim()) }.orEmpty() }
        val paragraphs = remember(textLines) { Paragraphs.of(textLines, timed = lines.isNotEmpty()) }
        val paragraphOf = remember(paragraphs) { paragraphs.flatMapIndexed { p, idx -> idx.map { it to p } }.toMap() }
        val songKey = state.song?.let { "${it.artist}|${it.title}".lowercase() }
        if (translation != null && songKey != null && paragraphs.isNotEmpty()) {
            LaunchedEffect(songKey, paragraphs) { onBindParagraphs(songKey, paragraphs.map { Paragraphs.text(textLines, it) }) }
        }
        val overrides = remember(translation, paragraphs) {
            val out = HashMap<Int, String>()
            if (translation != null) for (p in translation.shown) {
                val idx = paragraphs.getOrNull(p) ?: continue
                out.putAll(Paragraphs.spread(idx, translation.translated[p].orEmpty()))
            }
            out
        }
        val busyLines = remember(translation, paragraphs) { translation?.busy?.flatMap { paragraphs.getOrNull(it).orEmpty() }?.toSet().orEmpty() }
        // the AI services were removed while "✦ ИИ" was chosen: back to the translation on the phone
        LaunchedEffect(aiTranslate, translation?.engine) {
            if (!aiTranslate && translation?.engine == TranslationViewModel.ENGINE_AI) onEngine(TranslationViewModel.ENGINE_DEVICE)
        }
        // how translation works: the first times only, until a translation has worked
        val hintNow = remember(translateMode) { translateMode && translation?.hint == true }
        LaunchedEffect(hintNow) { if (hintNow) onHintShown() }
        if (translation != null && translateMode && textLines.isNotEmpty() && !noteOpen) {
            val err = translation.error
            when {
                err != null -> Note(err.asString())
                hintNow && translation.translated.isEmpty() -> Note(stringResource(
                    if (translation.engine == TranslationViewModel.ENGINE_AI) R.string.lyrics_translate_hint_ai else R.string.lyrics_translate_hint,
                ))
            }
        }
        // the text runs under the controls: they lie on dark glass, 60 % dark at the top edge to solid at the bottom,
        // so the next lines show through a little (the same idea as the glass header of the countries screen)
        var footerH by remember { mutableIntStateOf(0) }
        // the hints over the text go away once the user has done what they say a couple of times (they take space)
        val hintPrefs = LocalContext.current.let { c -> remember { c.getSharedPreferences("lyrics-hints", android.content.Context.MODE_PRIVATE) } }
        var tapUses by remember { mutableIntStateOf(hintPrefs.getInt("tap", 0)) }
        var listenUses by remember { mutableIntStateOf(hintPrefs.getInt("listen", 0)) }
        val footerDp = with(LocalDensity.current) { footerH.toDp() }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.fillMaxSize().padding(top = 10.dp)) {
                if (notes != null && noteOpen) SongNotePanel(notes, onNoteAgain, onNoteClose, Modifier.weight(1f)) else when {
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
                        if (!reader) Note(stringResource(R.string.lyrics_plain_only))
                        SyncedLines(textLines, null, now, Modifier.weight(1f), overrides, busyLines, plain = true, bottomPad = footerDp) { i ->
                            if (translateMode) paragraphOf[i]?.let(onToggleParagraph)
                        }
                    }
                    else -> {
                        val heard = pos
                        val tapped = manual
                        val shown = when {
                            heard != null -> heard + offsetMs
                            tapped != null -> tapped.first + (now - tapped.second)
                            else -> null
                        }
                        when {
                            listening -> if (listenUses < HINT_USES) Note(stringResource(R.string.lyrics_listen_hint, listenFrom.orEmpty()))
                            reader || translateMode -> Unit
                            heard == null && tapped == null -> Note(stringResource(R.string.lyrics_no_position))
                            tapUses < HINT_USES -> Note(stringResource(R.string.lyrics_tap_hint))
                        }
                        val holdSung: (Int) -> Unit = { i -> heard?.let { onSetOffset(lines[i].timeMs - it) } }
                        val onHold = if (listening) holdSung else null
                        SyncedLines(lines, if (reader && !listening) null else shown, now, Modifier.weight(1f), overrides, busyLines, plain = false, onLineHold = onHold, bottomPad = footerDp, follow = playingNow && !translateMode) { i ->
                            val lineAt = lines[i].timeMs
                            when {
                                translateMode -> paragraphOf[i]?.let(onToggleParagraph)
                                listening -> paragraphOf[i]?.let { p ->
                                    ParagraphClip.of(lines, paragraphs[p], offsetMs, listenDurationMs)?.let(onPlayClip)
                                    if (listenUses < HINT_USES) { listenUses++; hintPrefs.edit { putInt("listen", listenUses) } }
                                }
                                reader -> Unit
                                heard != null -> {
                                    onSetOffset(lineAt - heard)
                                    if (tapUses < HINT_USES) { tapUses++; hintPrefs.edit { putInt("tap", tapUses) } }
                                }
                                else -> manual = lineAt to System.currentTimeMillis()
                            }
                        }
                    }
                }
            }
            // the top edge of the text fades into the header
            Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(22.dp).background(Brush.verticalGradient(listOf(Bg.copy(alpha = 0.7f), Color.Transparent))))
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { footerH = it.height }
                    // 60 % dark at the top edge, solid from the middle down: nothing shows at the border with the player
                    .background(Brush.verticalGradient(0f to Bg.copy(alpha = 0.6f), 0.55f to Bg, 1f to Bg)),
            ) {
                if (lines.isNotEmpty() && (!reader || listening) && !noteOpen) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        ShiftButton(stringResource(R.string.lyrics_minus_big)) { onShift(-BIG_STEP_MS) }
                        ShiftButton(stringResource(R.string.lyrics_minus_small)) { onShift(-SMALL_STEP_MS) }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(R.string.lyrics_shift_label), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                            Text(
                                stringResource(R.string.lyrics_shift, String.format(Locale.US, "%+.1f", offsetMs / 1000.0)),
                                color = TextMain, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                            )
                        }
                        ShiftButton(stringResource(R.string.lyrics_plus_small)) { onShift(SMALL_STEP_MS) }
                        ShiftButton(stringResource(R.string.lyrics_plus_big)) { onShift(BIG_STEP_MS) }
                    }
                }
                // the controls, under the thumb
                val l = state.lyrics
                if (l != null && !noteOpen && (l.lines.isNotEmpty() || !l.plain.isNullOrBlank())) {
                    val clipboard = LocalClipboardManager.current
                    val context = LocalContext.current
                    val copied = stringResource(R.string.lyrics_copied)
                    // all buttons equally wide in one row; with the translation on they shrink to signs to make room
                    val compact = translation != null && translateMode
                    Row(
                        Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val cell = Modifier.weight(1f)
                        ControlChip(stringResource(if (compact) R.string.lyrics_copy_sign else R.string.lyrics_copy_short), modifier = cell) {
                            clipboard.setText(AnnotatedString(lyricsText(state.song, l)))
                            android.widget.Toast.makeText(context, copied, android.widget.Toast.LENGTH_SHORT).show()
                        }
                        if (translation != null) {
                            ControlChip(stringResource(if (compact) R.string.lyrics_translate_sign else R.string.lyrics_translate), translateMode, cell) {
                                translateMode = !translateMode; if (translateMode) listenMode = false
                            }
                        }
                        if (canListen) {
                            ControlChip(stringResource(if (compact) R.string.lyrics_listen_sign else R.string.lyrics_listen), listening, cell) {
                                listenMode = !listenMode; if (listenMode) translateMode = false
                            }
                        }
                        if (translation != null && translateMode) {
                            LanguageChip(translation.language, onLanguage, cell)
                            ControlChip(stringResource(R.string.lyrics_all_short), modifier = cell, onClick = onTranslateAll)
                            if (aiTranslate) {
                                val ai = translation.engine == TranslationViewModel.ENGINE_AI
                                ControlChip(stringResource(R.string.lyrics_engine_ai_short), ai, cell) {
                                    onEngine(if (ai) TranslationViewModel.ENGINE_DEVICE else TranslationViewModel.ENGINE_AI)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** a hint over the text is shown until the user has done what it says this many times */
private const val HINT_USES = 2

private enum class Gem { IDLE, BUSY, READY, FAILED }

/** the glow of a ready "meaning of the song" */
private val Ruby = Color(0xFFFF4F7B)

/**
 * "The meaning" / "the analysis": the gem in front tells the state — it turns and bounces while the request runs in
 * the background, glows (ruby / green) when the answer is ready, is red when it failed, plain amber otherwise.
 */
@Composable
private fun NoteButton(text: String, gem: Gem, glow: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    var turn = 0f
    var scale = 1f
    if (gem == Gem.BUSY) {
        val t = rememberInfiniteTransition(label = "gem")
        turn = t.animateFloat(0f, 360f, infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing)), label = "gem-turn").value
        scale = t.animateFloat(1f, 1.3f, infiniteRepeatable(tween(750), RepeatMode.Reverse), label = "gem-bounce").value
    }
    val color = when (gem) {
        Gem.READY -> glow
        Gem.FAILED -> ErrorRed
        else -> Hot
    }
    Row(
        Modifier.clip(shape).border(BorderStroke(1.dp, color.copy(alpha = if (gem == Gem.READY) 0.9f else 0.5f)), shape)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "✦", color = color, fontSize = 15.sp,
            style = if (gem == Gem.READY) TextStyle(shadow = Shadow(glow, Offset.Zero, 18f)) else TextStyle.Default,
            modifier = Modifier.graphicsLayer { rotationZ = turn; scaleX = scale; scaleY = scale },
        )
        Text(" $text", color = Hot, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
    }
}

/** A control under the text: all the same low height (caps text plus a few pixels), lit when on. */
@Composable
private fun ControlChip(text: String, on: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Text(
        text, color = if (on) Bg else Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = TextOverflow.Clip,
        modifier = modifier
            .clip(shape)
            .background(if (on) Sand else Bg)
            .border(BorderStroke(1.dp, Sand.copy(alpha = if (on) 1f else 0.5f)), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 4.dp),
    )
}

@Composable
private fun LanguageChip(language: String, onLanguage: (String) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        // short on the button ("РУС ▾"), the full names in the list
        ControlChip((SHORT[language] ?: language.uppercase()) + " ▾", modifier = Modifier.fillMaxWidth()) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = Panel) {
            for ((code, name) in LANGUAGES) {
                DropdownMenuItem(
                    text = { Text(name, color = if (code == language) Sand else TextMain) },
                    onClick = { open = false; if (code != language) onLanguage(code) },
                )
            }
        }
    }
}

/** The lines, the current one large and lit, its neighbours bright, the rest dim. [positionMs] null = no highlight. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SyncedLines(
    lines: List<LrcLine>,
    positionMs: Long?,
    now: Long,
    modifier: Modifier,
    /** translated text per line index, shown instead of the original */
    overrides: Map<Int, String>,
    /** lines whose paragraph is being translated */
    busy: Set<Int>,
    /** text without timing: blank lines are gaps, not "♪" */
    plain: Boolean,
    /** a long press on a line; null: none */
    onLineHold: ((Int) -> Unit)? = null,
    /** scroll to the current line (off on pause and while translating: the reader moves on his own) */
    follow: Boolean = true,
    /** room under the last line for the controls lying over the text */
    bottomPad: androidx.compose.ui.unit.Dp = 0.dp,
    onLineTap: (Int) -> Unit,
) {
    val current = positionMs?.let { LyricsSync.indexAt(lines, it) } ?: -1
    val listState = rememberLazyListState()
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    var touchedAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(dragged) { if (dragged) touchedAt = System.currentTimeMillis() }
    val following = follow && !dragged && now - touchedAt > PAUSE_AFTER_TOUCH_MS
    LaunchedEffect(current, following) {
        // keep two lines of context above the current one
        if (following && current >= 0) listState.animateScrollToItem((current - 2).coerceAtLeast(0))
    }
    LazyColumn(modifier.fillMaxWidth(), state = listState, contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp + bottomPad)) {
        itemsIndexed(lines) { i, line ->
            val near = current >= 0 && kotlin.math.abs(i - current) <= 2
            val translating = i in busy
            val translatedLine = overrides[i]
            // a translated paragraph spread over fewer lines leaves the rest empty
            if (translatedLine != null && translatedLine.isEmpty()) return@itemsIndexed
            Box(Modifier.fillMaxWidth()) {
            // a line being translated: a slow oscilloscope wave deep under it
            if (translating) TranslatingWave(Modifier.matchParentSize())
            Text(
                translatedLine ?: line.text.ifEmpty { if (plain) "" else "♪" },
                color = when {
                    translatedLine != null -> if (i == current) Star else Sand
                    i == current -> Lit
                    near -> TextMain
                    current < 0 -> TextMain
                    else -> Muted
                },
                fontSize = if (i == current) 21.sp else 17.sp,
                lineHeight = if (i == current) 28.sp else 24.sp,
                fontWeight = if (i == current) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.fillMaxWidth()
                    .combinedClickable(onLongClick = onLineHold?.let { hold -> { hold(i) } }) { onLineTap(i) }.padding(vertical = if (plain && line.text.isEmpty()) 2.dp else 5.dp),
            )
            }
        }
    }
}

/**
 * Three thin green sine waves, like a sound wave slowed down on an oscilloscope, drifting slowly under a line while
 * it is translated; soft (blurred where the system can) and faint, so the text stays readable on top.
 */
@Composable
private fun TranslatingWave(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "wave")
    val phase by t.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "wave-phase")
    val breath by t.animateFloat(0.55f, 1f, infiniteRepeatable(tween(1300), RepeatMode.Reverse), label = "wave-breath")
    Canvas(modifier.blur(1.5.dp)) {
        val mid = size.height / 2
        val stroke = Stroke(width = 1.4.dp.toPx())
        val waves = listOf(Triple(0.22f, 1.0f, 0f), Triple(0.15f, 1.7f, 1.3f), Triple(0.10f, 2.6f, 2.4f))
        for ((k, w) in waves.withIndex()) {
            val (amp, cycles, shift) = w
            val path = Path()
            var x = 0f
            while (x <= size.width) {
                val a = (x / size.width) * cycles * 2 * Math.PI.toFloat() + phase * (1 + k * 0.35f) + shift
                val y = mid + kotlin.math.sin(a) * size.height * amp * breath
                if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                x += 6f
            }
            drawPath(path, Lit.copy(alpha = 0.26f - k * 0.06f), style = stroke)
        }
    }
}

private val SHORT = mapOf(
    "ru" to "РУС", "en" to "ENG", "uk" to "УКР", "es" to "ESP", "de" to "DEU", "fr" to "FRA", "it" to "ITA",
    "pt" to "POR", "pl" to "POL", "tr" to "TUR", "zh" to "中文", "ja" to "日本", "ko" to "한국",
)

/** Languages offered for translation (ML Kit codes); names in their own language. */
private val LANGUAGES = listOf(
    "ru" to "Русский", "en" to "English", "uk" to "Українська", "es" to "Español", "de" to "Deutsch", "fr" to "Français",
    "it" to "Italiano", "pt" to "Português", "pl" to "Polski", "tr" to "Türkçe", "zh" to "中文", "ja" to "日本語", "ko" to "한국어",
)

/** The whole text for the clipboard: "Artist — Title", then the lines (or the plain text). */
private fun lyricsText(song: app.smradio.lyrics.Song?, l: app.smradio.lyrics.Lyrics): String {
    val body = if (l.lines.isNotEmpty()) l.lines.joinToString("\n") { it.text } else l.plain.orEmpty()
    return listOfNotNull(song?.let { "${it.artist} — ${it.title}" }, body).joinToString("\n\n")
}

/** One step of the timing shift: compact, so four fit beside the value on a phone. */
@Composable
private fun ShiftButton(text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Text(
        text, color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp,
        modifier = Modifier
            .clip(shape)
            .border(BorderStroke(1.dp, Sand.copy(alpha = 0.5f)), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
    )
}

@Composable
private fun Note(text: String) {
    Text(text, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(bottom = 8.dp))
}

private const val TICK_MS = 200L
private const val SMALL_STEP_MS = 500L
private const val BIG_STEP_MS = 5_000L
private const val PAUSE_AFTER_TOUCH_MS = 5_000L
private val CLOSE_DRAG = 96.dp
