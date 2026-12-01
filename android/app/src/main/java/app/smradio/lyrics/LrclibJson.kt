package app.smradio.lyrics

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** Answers of the LRCLIB API (lrclib.net/docs): one record from /api/get, a list from /api/search. */
object LrclibJson {
    fun record(body: String): Lyrics? =
        (runCatching { Json.parseToJsonElement(body) }.getOrNull() as? JsonObject)?.let(::toLyrics)

    /** The first result with synced lyrics, otherwise the first with plain text. */
    fun search(body: String): Lyrics? {
        val all = (runCatching { Json.parseToJsonElement(body) }.getOrNull() as? JsonArray ?: return null)
            .mapNotNull { (it as? JsonObject)?.let(::toLyrics) }
        return all.firstOrNull { it.lines.isNotEmpty() } ?: all.firstOrNull { !it.plain.isNullOrBlank() }
    }

    private fun toLyrics(o: JsonObject): Lyrics? {
        if ("id" !in o) return null
        val synced = o.text("syncedLyrics")
        val plain = o.text("plainLyrics")?.takeIf { it.isNotBlank() }
        val instrumental = (o["instrumental"] as? JsonPrimitive)?.booleanOrNull ?: false
        return Lyrics(synced?.let(LrcParser::parse).orEmpty(), plain, instrumental)
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
}
