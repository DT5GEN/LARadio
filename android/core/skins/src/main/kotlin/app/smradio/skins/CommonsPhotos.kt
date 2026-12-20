package app.smradio.skins

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.net.URLEncoder

/** The Wikimedia Commons API: one request for all picks (small copies, authors, licenses) and reading its answers. */
object CommonsPhotos {
    private const val API = "https://commons.wikimedia.org/w/api.php"

    fun requestUrl(picks: List<PhotoPick>, widthPx: Int): String {
        val titles = picks.joinToString("|") { "File:" + it.fileTitle }
        return apiUrl(
            "prop" to "imageinfo", "iiprop" to "url|extmetadata", "iiurlwidth" to widthPx.toString(),
            "iiextmetadatafilter" to "Artist|LicenseShortName", "titles" to titles,
        )
    }

    /** The free photos of [json], in the order of [picks]; null when it is not an answer (an error, a sign-in page). */
    fun parse(json: String, picks: List<PhotoPick>): List<HeaderPhoto>? {
        val byTitle = (pages(json) ?: return null).associateBy { key(title(it) ?: "") }
        return picks.mapNotNull { pick ->
            val info = byTitle[key(pick.fileTitle)]?.let(::info) ?: return@mapNotNull null
            photo(info, pick.fileTitle, pick.caption, PhotoFilter.evening(pick.fileTitle))
        }
    }

    internal fun apiUrl(vararg params: Pair<String, String>): String =
        API + "?action=query&format=json&formatversion=2" + params.joinToString("") { (k, v) -> "&" + k + "=" + URLEncoder.encode(v, "UTF-8") }

    /** The pages of an answer, none when nothing was found; null when [json] is not an answer of the API. */
    internal fun pages(json: String): List<JsonObject>? = try {
        val answer = Json.parseToJsonElement(json).jsonObject
        if ("error" in answer) null else answer["query"]?.jsonObject?.get("pages")?.jsonArray.orEmpty().mapNotNull { it as? JsonObject }
    } catch (_: Exception) {
        null
    }

    /** "File:Pier.jpg" → "Pier.jpg" */
    internal fun title(page: JsonObject): String? = page.text("title")?.removePrefix("File:")

    internal fun info(page: JsonObject, kind: String = "imageinfo"): JsonObject? = (page[kind] as? JsonArray)?.firstOrNull() as? JsonObject

    internal fun meta(info: JsonObject, name: String): String = (info["extmetadata"] as? JsonObject)?.value(name)?.let(::plain) ?: ""

    /** The photo described by [info]; null when its license does not let the app show it. */
    internal fun photo(info: JsonObject, title: String, caption: String, evening: Boolean): HeaderPhoto? {
        val license = meta(info, "LicenseShortName")
        if (!PhotoLicense.allowed(license)) return null
        return HeaderPhoto(
            title = title,
            caption = caption,
            imageUrl = info.text("thumburl") ?: info.text("url") ?: return null,
            pageUrl = info.text("descriptionurl") ?: "",
            author = meta(info, "Artist").ifEmpty { "Wikimedia Commons" },
            license = license,
            evening = evening,
        )
    }

    private val thumbWidth = Regex("/(\\d+)px-([^/]+)$")

    /** The same photo [widthPx] wide: Commons makes any width from the thumbnail address (for the big view, D-155). */
    fun sizedUrl(url: String, widthPx: Int): String =
        if (url.contains("/thumb/") && thumbWidth.containsMatchIn(url)) url.replace(thumbWidth, "/${widthPx}px-$2") else url

    /** "Santa_Monica Ferris.jpg" and "Santa Monica_Ferris.jpg" are the same file. */
    internal fun key(title: String) = title.replace('_', ' ').trim().lowercase()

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

internal fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
