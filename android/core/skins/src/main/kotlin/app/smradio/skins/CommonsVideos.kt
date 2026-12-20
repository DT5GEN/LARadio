package app.smradio.skins

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.util.Random

/** A clip that can be played: the address of a small copy, and the author and license to name while it is seen. */
data class HeaderVideo(val clip: VideoClip, val url: String, val pageUrl: String, val author: String, val license: String)

/** Videos on Wikimedia Commons: one request for all clips, the copy to play, the clip for a place. */
object CommonsVideos {
    /** enough for a polaroid; a clip is 1-3 MB */
    const val MAX_HEIGHT = 480

    fun requestUrl(clips: List<VideoClip>): String = CommonsPhotos.apiUrl(
        "prop" to "videoinfo", "viprop" to "url|derivatives|extmetadata", "viextmetadatafilter" to "Artist|LicenseShortName",
        "titles" to clips.map { it.fileTitle }.distinct().joinToString("|") { "File:$it" },
    )

    /** The [clips] that are free and have a copy to play; null when [json] is not an answer (an error, a sign-in page). */
    fun parse(json: String, clips: List<VideoClip>): List<HeaderVideo>? {
        val byTitle = (CommonsPhotos.pages(json) ?: return null).associateBy { CommonsPhotos.key(CommonsPhotos.title(it) ?: "") }
        return clips.mapNotNull { clip ->
            byTitle[CommonsPhotos.key(clip.fileTitle)]?.let { CommonsPhotos.info(it, "videoinfo") }?.let { video(it, clip) }
        }
    }

    private fun video(info: JsonObject, clip: VideoClip): HeaderVideo? {
        val license = CommonsPhotos.meta(info, "LicenseShortName")
        if (!PhotoLicense.allowed(license)) return null
        return HeaderVideo(
            clip = clip,
            url = copy(info) ?: return null,
            pageUrl = info.text("descriptionurl") ?: "",
            author = CommonsPhotos.meta(info, "Artist").ifEmpty { "Wikimedia Commons" },
            license = license,
        )
    }

    /** The biggest WebM up to [MAX_HEIGHT]: Android plays VP8 and VP9, but not Theora or the QuickTime copies. */
    private fun copy(info: JsonObject): String? = (info["derivatives"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        .filter { it.text("type")?.startsWith("video/webm") == true && it.height() in 1..MAX_HEIGHT }
        .maxByOrNull { it.height() }?.text("src")

    private fun JsonObject.height(): Int = (this["height"] as? JsonPrimitive)?.intOrNull ?: 0

    /** A clip for the photo called [caption], another than [last] if there is one; null when the place has none. */
    fun pick(videos: List<HeaderVideo>, caption: String, last: VideoClip?, random: Random): HeaderVideo? {
        val here = videos.filter { caption in it.clip.places }
        val fresh = here.filter { it.clip != last }.ifEmpty { here }
        return if (fresh.isEmpty()) null else fresh[random.nextInt(fresh.size)]
    }

    /** The files of [videos] as lines for the list of authors. */
    fun credits(videos: List<HeaderVideo>): List<HeaderPhoto> = videos.distinctBy { it.clip.fileTitle }
        .map { HeaderPhoto(it.clip.fileTitle, "▶ " + it.clip.caption, "", it.pageUrl, it.author, it.license) }
}
