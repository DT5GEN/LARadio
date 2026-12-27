package app.smradio.skins

/**
 * A few seconds of a video on Wikimedia Commons, one shot without cuts: from [startSec] to [endSec] of [fileTitle].
 * [places]: the captions of the photos it comes alive in.
 */
data class VideoClip(val fileTitle: String, val caption: String, val places: Set<String>, val startSec: Int, val endSec: Int)

/**
 * Videos of Los Angeles chosen by eye (docs/PROGRESS.md D-176): a search by category finds police, fires and old films.
 * Left out: downtown (signs on the towers), Sunset Boulevard (advertising), faces close by.
 */
object LaVideos {
    private const val VENICE = "Venice Beach 4K Drone in Los Angeles CA.webm"
    private const val HIGHWAY_1 = "California Highway 1 Hyperlapse (Malibu to Santa Monica to Venice Beach).webm"
    private const val SAN_ANTONIO = "Mount San Antonio in California, USA as viewed from a FPV drone.webm"
    private const val BACKBONE = "Backbone Trail b-roll (27154740062).webm"
    private const val ROUTE_2 = "California Route 2 time-lapse.webm"
    private const val FREEWAY = "Aerial views of freeway in Los Angeles, California, USA.webm"

    val clips = listOf(
        clip(VENICE, "Venice Breakwater", 112, 122, "Venice Beach"),
        clip(VENICE, "Venice Beach", 144, 153, "Venice Beach"),
        clip(VENICE, "Venice Beach Palms", 187, 203, "Venice Beach"),
        clip(VENICE, "Venice Canals", 155, 167, "Venice Canals"),
        clip(VENICE, "Over the Venice Canals", 169, 185, "Venice Canals"),
        clip("Malibu-Surfrider Beach-First Point.ogg", "Malibu Waves", 18, 32, "Malibu Beaches", "Point Dume", "Leo Carrillo"),
        clip(HIGHWAY_1, "Road along Malibu", 56, 74, "Malibu Beaches", "Will Rogers"),
        clip(BACKBONE, "Backbone Trail", 84, 91, "Santa Monica Mountains", "Topanga"),
        clip(BACKBONE, "Santa Monica Mountains", 16, 22, "Santa Monica Mountains", "Malibu Creek"),
        clip(SAN_ANTONIO, "Clouds over San Antonio", 0, 18, "Mount San Antonio"),
        clip(SAN_ANTONIO, "Slopes of San Antonio", 30, 48, "Mount San Antonio"),
        clip("Angeles National Forest from Mount Wilson.webm", "Clouds over Angeles Forest", 0, 18, "Angeles Forest"),
        clip(ROUTE_2, "Road to San Gabriel", 342, 357, "San Gabriel Mountains", "Angeles Forest"),
        clip(ROUTE_2, "Evening in San Gabriel", 582, 595, "San Gabriel Mountains"),
        clip(FREEWAY, "Freeway at Sunset", 14, 34, "City Panorama"),
        clip(FREEWAY, "Evening Freeways", 102, 122, "City Panorama"),
    )

    /** Whether a photo called [caption] can come alive. */
    fun has(caption: String): Boolean = clips.any { caption in it.places }

    private fun clip(file: String, caption: String, start: Int, end: Int, vararg places: String) =
        VideoClip(file, caption, places.toSet(), start, end)
}
