package app.smradio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.ai.SongPrompts
import app.smradio.debug.DebugLog
import app.smradio.lyrics.LrcLine
import app.smradio.lyrics.LyricsFit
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
 * timing exactly (with an unknown position it starts a clock from that line, [LyricsTap]). Scrolling by hand stops following
 * for a few seconds. With "Аа ПЕРЕВОД" on, a tap on a paragraph shows its translation and the next tap the original
 * ([TranslationViewModel]); the mode is off when the page opens, everywhere: a text is opened to be read (D-174).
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
    /** a recording from the middle: the line tapped (its time) is kept as the place; null: a clock starts from it ([tap]) */
    onPlace: ((Long) -> Unit)? = null,
    onPlayClip: (ParagraphClip.Range) -> Unit = {},
    /** "the meaning of the song" / "the detailed analysis"; null: no buttons */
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
    /** an AI service is connected; without one the AI buttons explain what is needed ([AiKeyWindow]) */
    aiReady: Boolean = false,
    onAddKey: () -> Unit = {},
    onEngine: (String) -> Unit = {},
    onHintShown: () -> Unit = {},
    /** the hints over the text go away once the user has done what they say a couple of times (they take space) */
    hints: LyricsHints = LyricsHints(),
    onHintUsed: (LyricsHint) -> Unit = {},
    /** landscape: the letters of the text are bigger (a setting) */
    big: Boolean = false,
    /** the place in the song from a tapped line, for a song whose [position] is unknown */
    tap: LyricsTap = LyricsTap(),
    /** portrait: the way into the car with this text; null: no button (the text is not of the song that sounds) */
    onCar: (() -> Unit)? = null,
    /** where the way back leads, written out; the sung line may be held as well as tapped */
    backTo: String? = null,
) {
    val zoom = if (landscape && big) BIG_ZOOM else 1f
    val currentPosition by rememberUpdatedState(position)
    val isPlaying by rememberUpdatedState(playing)
    val clock = remember { SmoothClock() }
    // known from the first frame: after a rotation the lit line must not go out and come back
    var pos by remember { mutableStateOf(clock.update(position(), System.currentTimeMillis(), playing())) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // the song began before we connected: a tap on the sung line starts a clock from it, it outlives this page
    val heardAt by rememberUpdatedState(tap.heardAt)
    var heardNow by remember { mutableLongStateOf(tap.heardAt()) }
    // taps translate paragraphs instead of setting the timing
    var translateMode by rememberTurnSaved("lyrics.translate") { false }
    // the reader with a recording: taps play paragraphs from it, a hold on the sung line sets the offset
    var listenMode by rememberTurnSaved("lyrics.listen") { false }
    // the reader with a recording of the song, or the page of a saved recording that plays now
    val canListen = listenFrom != null && state.lyrics?.lines?.isNotEmpty() == true
    val listening = canListen && listenMode
    val noteOpen = notes?.kind != null
    // back closes the answer first, then the lyrics
    BackHandler(enabled = noteOpen) { onNoteClose() }
    var needKey by rememberSaveable { mutableStateOf(false) }
    val askForKey = { DebugLog.i("AI", "нет ключа: показано окно"); needKey = true }
    if (needKey) AiKeyWindow(
        onAdd = { DebugLog.i("AI", "окно ключа: добавить"); needKey = false; onAddKey() },
        onLater = { DebugLog.i("AI", "окно ключа: позже"); needKey = false },
    )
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
            heardNow = heardAt()
            delay(TICK_MS)
        }
    }

    // landscape, in the car: the controls hide 4 s after the last touch and leave the text alone on the page
    val autoHide = remember { AutoHide() }
    var controls by remember { mutableStateOf(LyricsControls.ALL) }
    val dust = remember { DustField() }
    val hasText = state.lyrics?.let { it.lines.isNotEmpty() || !it.plain.isNullOrBlank() } == true
    val hold by rememberUpdatedState(translation?.busy?.isNotEmpty() == true || noteOpen || listening || !hasText)
    // the frame clock: the touches below read it too
    val hideClock = remember { longArrayOf(0L) }
    fun show(level: LyricsControls, why: String) {
        if (level != controls) DebugLog.i("Lyrics", why)
        controls = level
    }
    if (landscape) LaunchedEffect(Unit) {
        while (true) {
            onScreen.awaitOnScreen()
            hideClock[0] = withFrameMillis { it }
            val level = autoHide.tick(hideClock[0], hold)
            show(level, if (level == LyricsControls.NONE) "кнопки спрятаны: 4 с без касаний" else "кнопки вернулись")
            delay(HIDE_TICK_MS)
        }
    }
    val showAll = !landscape || controls == LyricsControls.ALL
    val showShift = !landscape || controls != LyricsControls.NONE
    // only the scrolling of the text by a finger comes here, not the text following the song
    val scrollWatch = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y != 0f) {
                    autoHide.scrolled(hideClock[0])
                    show(autoHide.level, "все кнопки вернулись: прокрутка")
                }
                return Offset.Zero
            }
        }
    }
    val lineTapped = {
        autoHide.tapped(hideClock[0])
        if (landscape) show(autoHide.level, "касание строки: только ряд сдвига")
    }
    // the clock started by a tap has its own shift: the kept offset belongs to songs whose position is known
    val shift: (Long) -> Unit = { by ->
        if (pos == null && tap.clock != null) tap.onShift(by) else onShift(by)
    }
    val shownShift = tap.clock?.takeIf { pos == null }?.shiftMs ?: offsetMs
    // landscape: the controls lie over the text and never move it, so their biggest height is kept once they hide
    var headerH by remember(landscape) { mutableIntStateOf(0) }
    var overlayTopH by remember(landscape) { mutableIntStateOf(0) }

    var drag by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val shownDrag by animateFloatAsState(drag, if (dragging) snap() else spring(), label = "lyrics-drag")
    val closeAt = with(LocalDensity.current) { CLOSE_DRAG.toPx() }
    Column(
        Modifier
            .fillMaxSize()
            .offset { IntOffset(0, shownDrag.roundToInt()) }
            .background(Bg)
            .then(if (landscape) Modifier.topInset() else Modifier)
            .padding(horizontal = 16.dp)
            .then(if (landscape) Modifier.nestedScroll(scrollWatch) else Modifier)
            .pointerInput(landscape) {
                if (!landscape) return@pointerInput
                // every touch keeps what shows; the tap itself goes on to the text and the buttons
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    autoHide.down(hideClock[0])
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                        if (change.changedToUpIgnoreConsumed()) break
                    }
                    autoHide.up(hideClock[0])
                }
            },
    ) {
        // the title row: drag down to close; the star belongs to the title, the controls are at the bottom
        val dragToClose = Modifier.pointerInput(Unit) {
            detectVerticalDragGestures(
                onDragStart = { dragging = true },
                onVerticalDrag = { change, dy -> change.consume(); drag = (drag + dy).coerceAtLeast(0f) },
                onDragEnd = { dragging = false; if (drag > closeAt) onBack() else drag = 0f },
                onDragCancel = { dragging = false; drag = 0f },
            )
        }
        val star: @Composable () -> Unit = {
            if (saved != null) Text(
                if (saved) "★" else "☆", color = Star, fontSize = 26.sp,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onToggleSave).padding(end = 8.dp),
            )
        }
        val close: @Composable () -> Unit = {
            Text(
                backTo ?: stringResource(R.string.lyrics_close), color = Sand, fontWeight = FontWeight.Bold, fontSize = if (backTo == null) 20.sp else 14.sp, maxLines = 1,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onBack).padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        if (landscape) Row(
            Modifier
                .fillMaxWidth()
                .then(dragToClose)
                .heightIn(min = with(LocalDensity.current) { headerH.toDp() })
                .onSizeChanged { headerH = maxOf(headerH, it.height) }
                .padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // the title goes with the buttons, and the song moves to its place: a long name fits then
            Box(Modifier.animateContentSize()) {
                Dissolving(showAll, dust, up = true) {
                    Row(Modifier.padding(end = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                        star()
                        Text(stringResource(R.string.lyrics_title), color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                    }
                }
            }
            // big enough to read from the driver's seat
            Text(
                state.song?.let { "${it.artist} — ${it.title}" }.orEmpty(), color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            close()
        } else if (backTo != null) ScreenHeader(stringResource(R.string.lyrics_title), onBack, Modifier.overMargins(16.dp).then(dragToClose), back = backTo)
        else ScreenHeader(
            stringResource(R.string.lyrics_title), onBack, Modifier.overMargins(16.dp).then(dragToClose),
            start = { Box(Modifier.padding(start = 4.dp)) { star() } }, end = close,
        )
        if (!landscape) state.song?.let {
            // one line that scrolls like the station line in the player
            MarqueeText(
                "${it.artist} — ${it.title}", Sand, 13.sp,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp), fontFamily = FontFamily.Monospace,
            )
        }
        val noteLang = translation?.language ?: "ru"
        if (notes != null) LaunchedEffect(state.song, noteLang) { if (state.song != null) onNotesSeen() }
        val songNow = state.song
        val noteButtons: @Composable () -> Unit = {
            if (notes != null && songNow != null && !noteOpen) {
                fun gem(kind: SongPrompts.Kind): Gem {
                    val key = SongNotesViewModel.keyOf(kind, songNow, noteLang)
                    return when {
                        key in notes.pending -> Gem.BUSY
                        key in notes.failed -> Gem.FAILED
                        key in notes.ready -> Gem.READY
                        else -> Gem.IDLE
                    }
                }
                // an answer kept from before opens without a key
                val tap = { kind: SongPrompts.Kind -> if (aiReady || gem(kind) == Gem.READY) onNote(kind) else askForKey() }
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NoteButton(stringResource(R.string.ai_gist), gem(SongPrompts.Kind.GIST), Ruby) { tap(SongPrompts.Kind.GIST) }
                    NoteButton(stringResource(R.string.ai_deep), gem(SongPrompts.Kind.DEEP), Lit) { tap(SongPrompts.Kind.DEEP) }
                }
            }
        }
        if (!landscape) noteButtons()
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
        LaunchedEffect(aiReady, translation?.engine) {
            if (!aiReady && translation?.engine == TranslationViewModel.ENGINE_AI) onEngine(TranslationViewModel.ENGINE_DEVICE)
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
        // landscape: the text moves towards the middle, nearer the driver sitting to the right
        val textIndent = if (landscape) TEXT_INDENT else 0f
        var footerH by remember(landscape) { mutableIntStateOf(0) }
        val footerDp = with(LocalDensity.current) { footerH.toDp() }
        val topPad = with(LocalDensity.current) { overlayTopH.toDp() }
        // the text sings on after the recording has ended: the light and "▶ СЛУШАТЬ" are at a wrong place
        // (an offset the listener has set is trusted: a station may cut the end of a song)
        val timesOff = remember(lines, listenDurationMs, offsetMs) { offsetMs == 0L && LyricsFit.runsPast(lines, listenDurationMs, offsetMs) }
        LaunchedEffect(timesOff, state.song) {
            if (timesOff) DebugLog.w("Lyrics", "время текста не совпадает с записью: запись ${(listenDurationMs ?: 0) / 1000} с, последняя строка на ${lines.last { it.text.isNotBlank() }.timeMs / 1000} с")
        }
        val hint: @Composable () -> Unit = {
            if (textLines.isNotEmpty() && !noteOpen) when {
                lines.isEmpty() -> if (!reader) Note(stringResource(R.string.lyrics_plain_only))
                listening -> if (timesOff || hints.shows(LyricsHint.LISTEN)) Note(stringResource(R.string.lyrics_listen_hint, listenFrom.orEmpty()))
                reader || translateMode -> Unit
                pos == null && tap.clock == null -> Note(stringResource(R.string.lyrics_no_position))
                timesOff -> Note(stringResource(R.string.lyrics_times_off))
                hints.shows(LyricsHint.TAP) -> Note(stringResource(R.string.lyrics_tap_hint))
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.fillMaxSize().padding(top = if (landscape) 2.dp else 10.dp)) {
                // a message instead of the text stands below the controls
                if (landscape && !hasText && !noteOpen) Spacer(Modifier.height(topPad))
                if (notes != null && noteOpen) SongNotePanel(notes, { if (aiReady) onNoteAgain() else askForKey() }, onNoteClose, Modifier.weight(1f)) else when {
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
                        if (!landscape) hint()
                        SyncedLines(textLines, null, now, Modifier.weight(1f), overrides, busyLines, plain = true, bottomPad = footerDp, indent = textIndent, zoom = zoom) { i ->
                            lineTapped()
                            if (translateMode) paragraphOf[i]?.let(onToggleParagraph)
                        }
                    }
                    else -> {
                        val heard = pos
                        val tapped = tap.clock
                        val shown = when {
                            heard != null -> heard + offsetMs
                            tapped != null -> tapped.at(heardNow)
                            else -> null
                        }
                        if (!landscape) hint()
                        val holdSung: (Int) -> Unit = { i -> heard?.let { onSetOffset(lines[i].timeMs - it) } }
                        val onHold = if (listening || backTo != null) holdSung else null
                        SyncedLines(lines, if (reader && !listening) null else shown, now, Modifier.weight(1f), overrides, busyLines, plain = false, onLineHold = onHold, bottomPad = footerDp, follow = playingNow && !translateMode, focus = if (landscape) TEXT_FOCUS else null, timing = offsetMs to tapped, indent = textIndent, zoom = zoom) { i ->
                            lineTapped()
                            val lineAt = lines[i].timeMs
                            when {
                                translateMode -> paragraphOf[i]?.let(onToggleParagraph)
                                listening -> paragraphOf[i]?.let { p ->
                                    ParagraphClip.of(lines, paragraphs[p], offsetMs, listenDurationMs)?.let(onPlayClip)
                                    onHintUsed(LyricsHint.LISTEN)
                                }
                                reader -> Unit
                                heard != null -> {
                                    onSetOffset(lineAt - heard)
                                    onHintUsed(LyricsHint.TAP)
                                }
                                onPlace != null -> onPlace(lineAt)
                                else -> tap.onTap(i, lineAt)
                            }
                        }
                    }
                }
            }
            // the top edge of the text fades into the header
            Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(22.dp).background(Brush.verticalGradient(listOf(Bg.copy(alpha = 0.7f), Color.Transparent))))
            if (landscape) Box(Modifier.align(Alignment.TopStart).fillMaxWidth().onSizeChanged { overlayTopH = maxOf(overlayTopH, it.height) }) {
                Dissolving(showAll, dust, up = true) {
                    Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(0f to Bg.copy(alpha = 0.95f), 1f to Bg.copy(alpha = 0.8f))).keepTaps()) {
                        noteButtons()
                        hint()
                    }
                }
            }
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { footerH = if (landscape) maxOf(footerH, it.height) else it.height }
                    // 60 % dark at the top edge, solid from the middle down: nothing shows at the border with the player
                    .background(Brush.verticalGradient(0f to Bg.copy(alpha = 0.6f), 0.55f to Bg, 1f to Bg)),
            ) {
                Dissolving(showShift, dust, up = false) {
                    // alone over the text in landscape, the row needs a darker ground to be read
                    Column(Modifier.fillMaxWidth().then(if (landscape) Modifier.background(Bg.copy(alpha = 0.7f)).keepTaps() else Modifier)) {
                        if (lines.isNotEmpty() && (!reader || listening) && !noteOpen) {
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                ShiftButton(stringResource(R.string.lyrics_minus_big)) { shift(-BIG_STEP_MS) }
                                ShiftButton(stringResource(R.string.lyrics_minus_small)) { shift(-SMALL_STEP_MS) }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(stringResource(R.string.lyrics_shift_label), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                                    Text(
                                        stringResource(R.string.lyrics_shift, String.format(Locale.US, "%+.1f", shownShift / 1000.0)),
                                        color = TextMain, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                                    )
                                }
                                ShiftButton(stringResource(R.string.lyrics_plus_small)) { shift(SMALL_STEP_MS) }
                                ShiftButton(stringResource(R.string.lyrics_plus_big)) { shift(BIG_STEP_MS) }
                            }
                        }
                    }
                }
                Dissolving(showAll, dust, up = false) {
                    Column(Modifier.fillMaxWidth().then(if (landscape) Modifier.keepTaps() else Modifier)) {
                        // the controls, under the thumb
                        val l = state.lyrics
                        if (l != null && !noteOpen && (l.lines.isNotEmpty() || !l.plain.isNullOrBlank())) {
                            val clipboard = LocalClipboardManager.current
                            val context = LocalContext.current
                            val copied = stringResource(R.string.lyrics_copied)
                            // all buttons equally wide in one row; with the translation on they shrink to signs to make room
                            val compact = translation != null && translateMode
                            // the way into the car: upright only, on the side there is the one in the column
                            val car = onCar?.takeIf { !landscape && !compact }
                            BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp)) {
                                val labels = listOfNotNull(
                                    ChipLabel(stringResource(R.string.lyrics_copy_short), stringResource(R.string.lyrics_copy_word), stringResource(R.string.lyrics_copy_sign)),
                                    if (translation == null) null else ChipLabel(stringResource(R.string.lyrics_translate), stringResource(R.string.lyrics_translate_word), stringResource(R.string.lyrics_translate_sign)),
                                    if (!canListen) null else ChipLabel(stringResource(R.string.lyrics_listen), stringResource(R.string.lyrics_listen_word), stringResource(R.string.lyrics_listen_sign)),
                                    if (car == null) null else ChipLabel(T.CAR),
                                )
                                val written = if (compact) labels.map { it.sign } else fitChips(labels, (maxWidth - CHIP_GAP * (labels.size - 1)) / labels.size)
                                // "⧉" comes from another, higher font: the others are stretched to it
                                Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(CHIP_GAP)) {
                                    val cell = Modifier.weight(1f).fillMaxHeight()
                                    val label = written.iterator()
                                    ControlChip(label.next(), modifier = cell) {
                                        clipboard.setText(AnnotatedString(lyricsText(state.song, l)))
                                        android.widget.Toast.makeText(context, copied, android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                    if (translation != null) {
                                        ControlChip(label.next(), translateMode, cell) {
                                            translateMode = !translateMode; if (translateMode) listenMode = false
                                        }
                                    }
                                    if (canListen) {
                                        ControlChip(label.next(), listening, cell) {
                                            listenMode = !listenMode; if (listenMode) translateMode = false
                                        }
                                    }
                                    if (car != null) ControlChip(label.next(), modifier = cell, onClick = car)
                                    if (translation != null && translateMode) {
                                        LanguageChip(translation.language, onLanguage, cell)
                                        ControlChip(stringResource(R.string.lyrics_all_short), modifier = cell, onClick = onTranslateAll)
                                        val ai = translation.engine == TranslationViewModel.ENGINE_AI
                                        ControlChip(stringResource(R.string.lyrics_engine_ai_short), ai, cell) {
                                            when {
                                                ai -> onEngine(TranslationViewModel.ENGINE_DEVICE)
                                                aiReady -> onEngine(TranslationViewModel.ENGINE_AI)
                                                else -> askForKey()
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            DustOverlay(dust, Modifier.matchParentSize())
        }
    }
}

/** A tap that misses a button must not reach the line of the text under it: it would change the timing. */
internal fun Modifier.keepTaps() = pointerInput(Unit) { detectTapGestures { } }

private const val BIG_ZOOM = 1.18f
private const val TICK_MS = 200L
private const val HIDE_TICK_MS = 100L

/** of the width of the text: about five letters */
private const val TEXT_INDENT = 0.13f

/** of the height of the text: where the sung line is kept in landscape */
private const val TEXT_FOCUS = 0.33f
private const val SMALL_STEP_MS = 500L
private const val BIG_STEP_MS = 5_000L
private val CLOSE_DRAG = 96.dp
private val CHIP_GAP = 6.dp
