package app.smradio.skins

/** The look of the home screen header (docs/PROGRESS.md D-151). */
enum class HeaderSkin {
    /** the plain header */
    OFF,
    /** three tilted polaroids to the right of the title */
    POLAROID,
    /** photos side by side across the whole header, darkened, with scan lines */
    COLLAGE;

    companion object {
        /** the collage until another look is chosen (D-226) */
        fun of(key: String?): HeaderSkin = entries.firstOrNull { it.name == key } ?: COLLAGE
    }
}

/** A free photo of Los Angeles with what its license asks us to show: the author and the license. */
data class HeaderPhoto(
    val title: String,
    /** the place, in Russian, written on the polaroid */
    val caption: String,
    /** the small copy (a few hundred pixels wide) */
    val imageUrl: String,
    /** the photo's page on Wikimedia Commons */
    val pageUrl: String,
    val author: String,
    val license: String,
    /** taken at sunset or at night: shown more often in the evening */
    val evening: Boolean = false,
)

/** One photo chosen by name on Wikimedia Commons, with the caption for it. */
data class PhotoPick(val fileTitle: String, val caption: String)

/** Licenses that let the app show a changed copy (cropped, tinted) with the author named. */
object PhotoLicense {
    fun allowed(shortName: String): Boolean {
        val l = shortName.trim().uppercase()
        if (l.isEmpty()) return false
        if (l.contains("NC") || l.contains("ND")) return false
        return l.startsWith("CC BY") || l.startsWith("CC0") || l.startsWith("PUBLIC DOMAIN") || l.startsWith("PD")
    }
}

/** The settings screen lists every photo shown: «place — author, license». */
object PhotoCredits {
    /** [caption]: as the interface calls the place */
    fun line(p: HeaderPhoto, caption: String = p.caption): String = "$caption — ${p.author}, ${p.license}"
}
