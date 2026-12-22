package app.smradio.playback.rec

import kotlin.math.abs

/** A saved song as [SongTakes] sees it. [kind] "song" (REC) or "show" (a whole broadcast). */
data class SongTake(
    val id: String,
    val artist: String?,
    val title: String,
    val durationSec: Int,
    val sizeBytes: Long,
    val partial: Boolean,
    val kind: String,
    val broken: Boolean,
    val timeMs: Long,
    /** so many frames are missing that it is heard ([FrameChain]) */
    val gappy: Boolean = false,
)

/**
 * The same song recorded more than once (D-154): which take stays. An unreadable take always loses; then the
 * longer one (it is the more complete one), then the better quality (bytes per second), then a whole take over
 * one saved from the middle; when nothing differs the older one stays. A take with gaps in the sound gives way to one
 * without them unless it is longer: then both stay, which of them is worth more is for the listener to say. Only songs with an artist are compared —
 * «Запись с 21:05» and whole broadcasts are never merged.
 */
object SongTakes {
    /** lengths closer than this are the same song length (stations cut a little differently) */
    private const val SAME_LENGTH_SEC = 5
    /** qualities closer than this are the same quality */
    private const val SAME_QUALITY = 0.1

    private val noise = Regex("[^\\p{L}\\p{N}]+")

    fun key(artist: String?, title: String): String? {
        val a = artist?.lowercase()?.replace(noise, " ")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val t = title.lowercase().replace(noise, " ").trim().takeIf { it.isNotEmpty() } ?: return null
        return "$a|$t"
    }

    /** «Artist - Title» from the station, split the way a saved recording is ([TrackRecorder]). */
    fun keyOfTitle(icyTitle: String): String? {
        if (!icyTitle.contains(" - ")) return null
        return key(icyTitle.substringBefore(" - "), icyTitle.substringAfter(" - "))
    }

    /** Is a song with this station title already among the recordings: the listener records it again, he likes it. */
    fun inLibrary(takes: List<SongTake>, icyTitle: String): Boolean {
        val k = keyOfTitle(icyTitle) ?: return false
        return takes.any { it.kind == "song" && key(it.artist, it.title) == k }
    }

    /** The takes of the song of [id] that should be deleted, the best one kept. Empty for anything not comparable. */
    fun losers(takes: List<SongTake>, id: String): List<String> {
        val same = sameSong(takes, id)
        if (same.size < 2) return emptyList()
        val (gappy, whole) = same.filter { !it.broken }.ifEmpty { same }.partition { it.gappy }
        val best = whole.best()
        val longer = gappy.filter { best == null || it.durationSec - best.durationSec > SAME_LENGTH_SEC }.best()
        return same.filter { it.id != best?.id && it.id != longer?.id }.map { it.id }
    }

    /** All takes of the song of [id], itself too. Empty for anything not comparable. */
    fun sameSong(takes: List<SongTake>, id: String): List<SongTake> {
        val new = takes.find { it.id == id }?.takeIf { it.kind == "song" } ?: return emptyList()
        val k = key(new.artist, new.title) ?: return emptyList()
        return takes.filter { it.kind == "song" && key(it.artist, it.title) == k }
    }

    private fun List<SongTake>.best(): SongTake? = reduceOrNull { a, b -> if (better(b, a)) b else a }

    /** Is [a] a better take than [b]? Gaps are not looked at here. */
    fun better(a: SongTake, b: SongTake): Boolean {
        if (a.broken != b.broken) return !a.broken
        if (abs(a.durationSec - b.durationSec) > SAME_LENGTH_SEC) return a.durationSec > b.durationSec
        val qa = rate(a)
        val qb = rate(b)
        if (qa > 0 && qb > 0 && abs(qa - qb) / maxOf(qa, qb) > SAME_QUALITY) return qa > qb
        if (a.partial != b.partial) return !a.partial
        return a.timeMs < b.timeMs
    }

    private fun rate(t: SongTake): Double = if (t.durationSec > 0) t.sizeBytes.toDouble() / t.durationSec else 0.0
}
