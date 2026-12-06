package app.smradio.skins

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder

/** One request to the Wikimedia Commons API for all picks: small copies, authors and licenses. */
object CommonsPhotos {
    private const val API = "https://commons.wikimedia.org/w/api.php"

    fun requestUrl(picks: List<PhotoPick>, widthPx: Int): String {
        val titles = picks.joinToString("|") { "File:" + it.fileTitle }
        val params = listOf(
            "action" to "query", "format" to "json", "formatversion" to "2", "prop" to "imageinfo",
            "iiprop" to "url|extmetadata", "iiurlwidth" to widthPx.toString(),
            "iiextmetadatafilter" to "Artist|LicenseShortName", "titles" to titles,
        )
        return API + "?" + params.joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, "UTF-8") }
    }

    /** The free photos of [json], in the order of [picks]; anything missing or not free is left out. */
    fun parse(json: String, picks: List<PhotoPick>): List<HeaderPhoto> {
        val pages = try {
            Json.parseToJsonElement(json).jsonObject["query"]?.jsonObject?.get("pages")?.jsonArray ?: return emptyList()
        } catch (_: Exception) {
            return emptyList()
        }
        val byTitle = pages.mapNotNull { it as? JsonObject }.associateBy { key(it.text("title") ?: "") }
        return picks.mapNotNull { pick ->
            val page = byTitle[key("File:" + pick.fileTitle)] ?: return@mapNotNull null
            val info = (page["imageinfo"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return@mapNotNull null
            val meta = info["extmetadata"] as? JsonObject
            val license = meta?.value("LicenseShortName")?.let(::plain) ?: ""
            if (!PhotoLicense.allowed(license)) return@mapNotNull null
            HeaderPhoto(
                title = pick.fileTitle,
                caption = pick.caption,
                imageUrl = info.text("thumburl") ?: info.text("url") ?: return@mapNotNull null,
                pageUrl = info.text("descriptionurl") ?: "",
                author = meta?.value("Artist")?.let(::plain)?.ifEmpty { null } ?: "Wikimedia Commons",
                license = license,
            )
        }
    }

    private val thumbWidth = Regex("/(\\d+)px-([^/]+)$")

    /** The same photo [widthPx] wide: Commons makes any width from the thumbnail address (for the big view, D-155). */
    fun sizedUrl(url: String, widthPx: Int): String =
        if (url.contains("/thumb/") && thumbWidth.containsMatchIn(url)) url.replace(thumbWidth, "/${widthPx}px-$2") else url

    /** "File:Santa_Monica Ferris.jpg" and "File:Santa Monica_Ferris.jpg" are the same file. */
    private fun key(title: String) = title.replace('_', ' ').trim().lowercase()

    private fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.value(name: String): String? = (this[name] as? JsonObject)?.text("value")

    private val tag = Regex("<[^>]*>")
    private val entities = mapOf("&amp;" to "&", "&quot;" to "\"", "&#39;" to "'", "&lt;" to "<", "&gt;" to ">", "&nbsp;" to " ")

    /** HTML of the Commons description page as one line of text. */
    private fun plain(html: String): String {
        var s = tag.replace(html, "")
        for ((k, v) in entities) s = s.replace(k, v)
        return s.replace(Regex("\\s+"), " ").trim()
    }
}

/** The photos the app found, kept in a file between launches. */
object HeaderPhotoCodec {
    fun encode(photos: List<HeaderPhoto>): String = JsonArray(photos.map { p ->
        JsonObject(mapOf(
            "title" to JsonPrimitive(p.title), "caption" to JsonPrimitive(p.caption), "imageUrl" to JsonPrimitive(p.imageUrl),
            "pageUrl" to JsonPrimitive(p.pageUrl), "author" to JsonPrimitive(p.author), "license" to JsonPrimitive(p.license),
        ))
    }).toString()

    fun decode(text: String): List<HeaderPhoto> = try {
        Json.parseToJsonElement(text).jsonArray.map { e ->
            val o = e.jsonObject
            fun s(k: String) = o[k]?.jsonPrimitive?.content ?: ""
            HeaderPhoto(s("title"), s("caption"), s("imageUrl"), s("pageUrl"), s("author"), s("license"))
        }.filter { it.imageUrl.isNotEmpty() }
    } catch (_: Exception) {
        emptyList()
    }
}
