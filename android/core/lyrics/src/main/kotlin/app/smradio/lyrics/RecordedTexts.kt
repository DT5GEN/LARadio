package app.smradio.lyrics

import kotlin.math.abs
import kotlinx.coroutines.CancellationException

/** A recording as its text sees it: [song] cleaned by [TrackName], when it was made, was it saved from the middle. */
data class RecordedSong(val id: String, val song: Song, val timeMs: Long, val partial: Boolean)

/** What the phone allows now. */
data class Net(val online: Boolean, val unmetered: Boolean, val visible: Boolean)

/** The base did not have the song [count] times, the last time at [at]. */
data class TextTry(val count: Int, val at: Long)

/** Songs that were not in the base ([PrefsTextTries] in the app). */
interface TextTries {
    fun get(key: String): TextTry?
    fun put(key: String, value: TextTry)
}

/**
 * The texts of recorded songs are kept by themselves and for good: a recording is listened to without a network. They
 * lie among the saved ones with a mark of their own ([SavedLyrics.auto]). What the listener has starred is never
 * replaced, and a kept text is the very one the recording shows now, so a shift set for it stays right.
 */
class RecordedTexts(
    private val library: SavedLyricsLibrary,
    private val base: LyricsRepository,
    private val tries: TextTries,
    private val now: () -> Long = System::currentTimeMillis,
) {
    enum class Result { SAVED, NOT_FOUND, FAILED }

    // the network or the base does not answer: nobody is asked for a while, longer after each failure
    private var failures = 0
    private var pausedUntil = 0L

    /** Recordings that still need a text, one for a song (the whole one, then the newest), the newest first. */
    private fun missing(recs: List<RecordedSong>): List<RecordedSong> {
        val kept = library.items.value.groupBy { SongMatch.same(it.song) }
        return recs.groupBy { SongMatch.same(it.song) }
            .mapNotNull { (key, same) -> best(same).takeUnless { r -> kept[key].orEmpty().any { !it.auto || it.fits(r.song) } } }
            .sortedByDescending { it.timeMs }
    }

    /** Texts the phone has already (they were read once) are kept at once; how many. */
    suspend fun keepKnown(recs: List<RecordedSong>): Int {
        val found = missing(recs).mapNotNull { r -> base.known(r.song)?.takeIf(::hasWords)?.let { r.song to it } }
        if (found.isNotEmpty()) library.keepRecorded(found.map { (song, text) -> auto(song, text) })
        return found.size
    }

    /** Whose text to ask for now; null: nobody's. Old recordings wait for the screen and Wi-Fi. */
    fun next(recs: List<RecordedSong>, net: Net): RecordedSong? {
        if (!net.online || now() < pausedUntil) return null
        return missing(recs).firstOrNull { r ->
            val fresh = now() - r.timeMs < FRESH_MS
            (fresh || net.visible && net.unmetered) &&
                tries.get(tryKey(r))?.let { now() - it.at >= GAPS_DAYS[(it.count - 1).coerceIn(GAPS_DAYS.indices)] * DAY_MS } != false
        }
    }

    suspend fun keep(r: RecordedSong): Result {
        val found = try {
            base.find(r.song)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failures++
            pausedUntil = now() + if (failures == 1) FIRST_PAUSE_MS else LONG_PAUSE_MS
            return Result.FAILED
        }
        failures = 0
        if (found == null || !hasWords(found)) {
            tries.put(tryKey(r), TextTry((tries.get(tryKey(r))?.count ?: 0) + 1, now()))
            return Result.NOT_FOUND
        }
        library.keepRecorded(listOf(auto(r.song, found)))
        return Result.SAVED
    }

    /** The recordings were [before] and are [after] now: the texts of songs with no recording left go; how many. */
    fun onGone(before: List<RecordedSong>, after: List<RecordedSong>): Int {
        val left = after.map { SongMatch.same(it.song) }.toSet()
        val gone = before.map { SongMatch.same(it.song) }.toSet() - left
        if (gone.isEmpty()) return 0
        val keys = library.items.value.filter { it.auto && SongMatch.same(it.song) in gone }.map { it.key }.toSet()
        if (keys.isNotEmpty()) library.dropRecorded(keys)
        return keys.size
    }

    private fun auto(song: Song, text: Lyrics) = SavedLyrics.of(song, text, now()).copy(auto = true)

    private fun hasWords(l: Lyrics) = !l.instrumental && (l.lines.isNotEmpty() || !l.plain.isNullOrBlank())

    /** a longer take of the song may have another text: it is asked for on its own */
    private fun tryKey(r: RecordedSong) = "${SongMatch.same(r.song)}|${r.song.durationSec ?: ""}"

    companion object {
        private const val DAY_MS = 24 * 3_600_000L
        private const val FRESH_MS = DAY_MS
        private val GAPS_DAYS = listOf(1, 7, 30)
        private const val FIRST_PAUSE_MS = 2 * 60_000L
        private const val LONG_PAUSE_MS = 10 * 60_000L

        private fun best(same: List<RecordedSong>): RecordedSong =
            same.minWith(compareBy<RecordedSong> { it.partial }.thenByDescending { it.timeMs })

        /**
         * [chosen] becomes the text of [song]: its recordings whose lines now have other times than in the text they
         * showed ([texts]). A shift found for the old text is wrong for them.
         */
        suspend fun retimed(song: Song, chosen: Lyrics, recs: List<RecordedSong>, texts: LyricsRepository): Set<String> {
            val want = SongMatch.same(song)
            return recs.filter { SongMatch.same(it.song) == want && texts.known(it.song)?.sameTimes(chosen) != true }.map { it.id }.toSet()
        }

        /** The recording whose text [song] has, whatever way the name is written. */
        fun recordingOf(song: Song, recs: List<RecordedSong>): RecordedSong? {
            val want = SongMatch.same(song)
            return recs.filter { SongMatch.same(it.song) == want }.takeIf { it.isNotEmpty() }?.let(::best)
        }
    }
}

/** The text was found for a recording of this length: the lines are timed for it. */
internal fun SavedLyrics.fits(song: Song): Boolean =
    durationSec == song.durationSec || durationSec != null && song.durationSec != null && abs(durationSec - song.durationSec) <= SAME_LENGTH_SEC

private const val SAME_LENGTH_SEC = 3
