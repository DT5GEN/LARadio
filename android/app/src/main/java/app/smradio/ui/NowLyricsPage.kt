package app.smradio.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.smradio.ai.SongPrompts
import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.Song
import app.smradio.lyrics.TappedClock
import app.smradio.playback.OpenedFiles
import app.smradio.playback.rec.Recording
import app.smradio.ui.nav.Destination
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The lyrics of what sounds now, over the section screen. While a saved recording plays it is the same page as
 * from "saved lyrics": "▶ СЛУШАТЬ" plays its paragraphs, and the offset is the recording's own (kept), not the
 * radio song's.
 */
@Composable
internal fun NowLyricsPage(
    m: AppModels,
    playingRec: Recording?,
    /** there is a text to save (not an instrumental, not empty) */
    lyricsReady: Boolean,
    landscape: Boolean,
    songNow: () -> Song?,
    position: () -> Long?,
    playing: () -> Boolean,
    onCar: () -> Unit,
) {
    val lyricsState by m.lyrics.state.collectAsState()
    val lyricsOffset by m.lyrics.offsetMs.collectAsState()
    val listenOffsets by m.listen.offsets.collectAsState()
    val hints by m.lyrics.hints.collectAsState()
    val savedLyrics by m.savedLyrics.saved.collectAsState()
    val translation by m.translation.state.collectAsState()
    val notes by m.notes.state.collectAsState()
    val aiConfig by m.ai.config.collectAsState()
    val settings by m.settings.settings.collectAsState()
    LyricsScreen(
        big = settings.bigLyrics,
        state = lyricsState,
        offsetMs = playingRec?.let { listenOffsets[it.id] ?: 0L } ?: lyricsOffset,
        position = position,
        playing = playing,
        landscape = landscape,
        onShift = { d -> if (playingRec != null) m.listen.shift(playingRec.id, d) else m.lyrics.shift(d) },
        onSetOffset = { v -> if (playingRec != null) m.listen.set(playingRec.id, v) else m.lyrics.setOffset(v) },
        onRetry = { m.lyrics.load(songNow()) },
        onBack = m.nav::back,
        hints = hints,
        onHintUsed = m.lyrics::hintUsed,
        // of a recording from the middle, only once its place in the song is known: the paragraphs would be wrong
        listenFrom = playingRec?.takeIf { !it.partial || it.id in listenOffsets }?.let { recordingLabel(it) },
        onPlace = playingRec?.let { r -> { lineMs -> m.listen.set(r.id, lineMs - m.player.recPlay.value.posMs) } },
        listenDurationMs = playingRec?.durationSec?.takeIf { it > 0 }?.let { it * 1000L },
        onPlayClip = { range -> playingRec?.let { m.player.playClip(it.id, range.startMs, range.endMs) } },
        saved = lyricsState.song?.takeIf { lyricsReady }?.let { m.savedLyrics.isSaved(it, savedLyrics) },
        onToggleSave = {
            val s = lyricsState.song
            val l = lyricsState.lyrics
            if (s != null && l != null) m.savedLyrics.toggleSave(s, l)
        },
        translation = translation,
        onBindParagraphs = m.translation::bind,
        onToggleParagraph = m.translation::toggle,
        onTranslateAll = m.translation::toggleAll,
        onLanguage = m.translation::setLanguage,
        aiReady = aiConfig.profiles.isNotEmpty(), onAddKey = { m.nav.open(Destination.AiServices) },
        onEngine = m.translation::setEngine,
        onHintShown = m.translation::hintShown,
        notes = notes,
        onNote = { k -> m.notes.explain(k, lyricsState.song, lyricsState.lyrics, translation.language) },
        onNoteAgain = m.notes::again,
        onNoteClose = m.notes::close,
        onNotesSeen = { lyricsState.song?.let { m.notes.check(it, translation.language) } },
        tap = m.lyrics.tap(radio = playingRec == null),
        onCar = onCar,
    )
}

/** The same lyrics for the car screen: the offset is the recording's own while one plays. */
@Composable
internal fun carLyrics(m: AppModels, playingRec: Recording?, position: () -> Long?, playing: () -> Boolean): CarLyrics {
    val state by m.lyrics.state.collectAsState()
    val offset by m.lyrics.offsetMs.collectAsState()
    val offsets by m.listen.offsets.collectAsState()
    return CarLyrics(
        state = state,
        offsetMs = playingRec?.let { offsets[it.id] ?: 0L } ?: offset,
        position = position,
        playing = playing,
        onShift = { d -> if (playingRec != null) m.listen.shift(playingRec.id, d) else m.lyrics.shift(d) },
        onSetOffset = { v -> if (playingRec != null) m.listen.set(playingRec.id, v) else m.lyrics.setOffset(v) },
        onPlace = playingRec?.let { r -> { lineMs -> m.listen.set(r.id, lineMs - m.player.recPlay.value.posMs) } },
        tap = m.lyrics.tap(radio = playingRec == null),
    )
}

/**
 * The place in a radio song that the radio does not give, from the line the listener tapped: [clock] runs by [heardAt]
 * (the moment of the broadcast that is heard). Kept by [LyricsViewModel], the pages only show it.
 */
class LyricsTap(
    val clock: TappedClock? = null,
    val heardAt: () -> Long = { 0L },
    val onTap: (line: Int, lineMs: Long) -> Unit = { _, _ -> },
    val onShift: (Long) -> Unit = {},
)

/** [radio]: false while a saved recording plays, its place is kept with the recording. */
@Composable
internal fun LyricsViewModel.tap(radio: Boolean): LyricsTap {
    val clock by tapped.collectAsState()
    return LyricsTap(clock.takeIf { radio }, ::heardAt, ::tapLine, ::shiftTapped)
}

/** Asks the AI about the song; the lyrics go with the question as plain text. */
internal fun SongNotesViewModel.explain(kind: SongPrompts.Kind, song: Song?, lyrics: Lyrics?, language: String) {
    if (song != null) request(kind, song, lyrics?.let { x -> x.lines.joinToString("\n") { it.text }.ifBlank { x.plain.orEmpty() } }, language)
}

/** "POWER 106 · 01.12": which recording the paragraphs of the lyrics play from. */
internal fun recordingLabel(r: Recording): String {
    if (r.kind == OpenedFiles.KIND) return r.fileName
    val date = SimpleDateFormat("dd.MM", Locale.getDefault()).format(Date(r.timeMs))
    return listOf(r.stationName, date).filter { it.isNotBlank() }.joinToString(" · ")
}
