package app.smradio.playback

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * The link of a shared station (D-228): its id, its country and its name, never an address of a stream. What comes from a
 * link was written by somebody else: the id and the country must fit their patterns, the name is only shown and searched by.
 */
@ConsistentCopyVisibility
data class StationLink private constructor(val id: String, val country: String, val name: String) {
    val url: String get() = "$SITE/?id=$id&c=$country&n=" + URLEncoder.encode(name, "UTF-8").replace("+", "%20")

    /** The first eight signs of the station's number in Radio Browser, when the id is made of it ("rb-de-0123abcd"). */
    val uuidStart: String? get() = id.removePrefix("rb-$country-").takeIf { it != id && UUID_START.matches(it) }

    companion object {
        const val NAME_MAX = 80
        private const val SITE = "https://dt5gen.github.io/LARadio/s"
        private val PLACES = setOf(SITE, "$SITE/", "$SITE/index.html", "smradio://station", "smradio://station/")
        private val ID = Regex("[a-z0-9][a-z0-9-]{0,79}")
        private val COUNTRY = Regex("[a-z]{2}")
        private val UUID_START = Regex("[0-9a-f]{8}")

        /** Added by the listener by hand or from a file: nobody else can find it. */
        fun isOwn(id: String): Boolean = id.startsWith("u-")

        fun of(id: String, country: String, name: String): StationLink? =
            if (ID.matches(id) && COUNTRY.matches(country) && !isOwn(id)) StationLink(id, country, clean(name)) else null

        /** An address the app opens as a shared station, a spoiled one too. */
        fun isLink(text: String?): Boolean = text != null && text.substringBefore('#').substringBefore('?') in PLACES

        /** Null: not such an address, or its id or country is not one. */
        fun parse(text: String?): StationLink? {
            if (text == null || !isLink(text)) return null
            val given = HashMap<String, String>()
            for (part in text.substringBefore('#').substringAfter('?', "").split('&')) given.putIfAbsent(part.substringBefore('='), decode(part.substringAfter('=', "")))
            return of(given["id"].orEmpty(), given["c"].orEmpty(), given["n"].orEmpty())
        }

        private fun decode(s: String): String = try { URLDecoder.decode(s, "UTF-8") } catch (_: IllegalArgumentException) { "" }

        /** One line without control signs and the marks that turn the direction of the text, [NAME_MAX] signs at the most. */
        private fun clean(name: String): String {
            val out = StringBuilder()
            var n = 0
            var i = 0
            while (i < name.length && n < NAME_MAX) {
                val c = name.codePointAt(i)
                i += Character.charCount(c)
                when (Character.getType(c).toByte()) {
                    Character.CONTROL, Character.FORMAT, Character.SURROGATE, Character.PRIVATE_USE, Character.UNASSIGNED, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR -> continue
                }
                if (Character.isSpaceChar(c)) { if (out.isEmpty() || out.last() == ' ') continue; out.append(' ') } else out.appendCodePoint(c)
                n++
            }
            return out.trim().toString()
        }
    }
}
