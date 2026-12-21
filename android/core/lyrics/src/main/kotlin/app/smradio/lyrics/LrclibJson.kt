package app.smradio.lyrics

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.abs

/** Answers of the LRCLIB API (lrclib.net/docs): one record from /api/get, a list from /api/search. */
object LrclibJson {
    fun record(body: String): Lyrics? =
        (runCatching { Json.parseToJsonElement(body) }.getOrNull() as? JsonObject)?.let(::toLyrics)

    /**
     * The first result with synced lyrics, otherwise the first with plain text. With a known length ([durationSec]) the
     * version nearest to it: a concert version has other times.
     */
    fun search(body: String, durationSec: Int? = null): Lyrics? {
        val all = (runCatching { Json.parseToJsonElement(body) }.getOrNull() as? JsonArray ?: return null)
            .mapNotNull { (it as? JsonObject)?.let(::toLyrics) }
        val synced = all.filter { it.lines.isNotEmpty() }
        val nearest = if (durationSec == null) synced.firstOrNull() else synced.minByOrNull { l -> l.durationSec?.let { abs(it - durationSec) } ?: Int.MAX_VALUE }
        return nearest ?: all.firstOrNull { !it.plain.isNullOrBlank() }
    }

    /** All results of /api/search that have some text, in the order of the answer. */
    fun hits(body: String): List<LyricsHit> =
        (runCatching { Json.parseToJsonElement(body) }.getOrNull() as? JsonArray).orEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val lyrics = toLyrics(o)?.takeIf { it.lines.isNotEmpty() || !it.plain.isNullOrBlank() } ?: return@mapNotNull null
            val artist = o.text("artistName")?.trim().orEmpty()
            val title = (o.text("trackName") ?: o.text("name"))?.trim().orEmpty()
            if (artist.isEmpty() || title.isEmpty()) return@mapNotNull null
            val duration = (o["duration"] as? JsonPrimitive)?.doubleOrNull?.toInt()?.takeIf { it > 0 }
            LyricsHit(Song(artist, title, duration), o.text("albumName")?.takeIf { it.isNotBlank() }, lyrics)
        }

    private fun toLyrics(o: JsonObject): Lyrics? {
        if ("id" !in o) return null
        val synced = o.text("syncedLyrics")
        val plain = o.text("plainLyrics")?.takeIf { it.isNotBlank() }
        val instrumental = (o["instrumental"] as? JsonPrimitive)?.booleanOrNull ?: false
        val duration = (o["duration"] as? JsonPrimitive)?.doubleOrNull?.toInt()?.takeIf { it > 0 }
        return Lyrics(synced?.let(LrcParser::parse).orEmpty(), plain, instrumental, duration)
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
}
