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
        clip(VENICE, "Волнорез в Венис", 112, 122, "Венис-Бич"),
        clip(VENICE, "Венис-Бич", 144, 153, "Венис-Бич"),
        clip(VENICE, "Пальмы Венис-Бич", 187, 203, "Венис-Бич"),
        clip(VENICE, "Каналы Венис", 155, 167, "Каналы Венис"),
        clip(VENICE, "Над каналами Венис", 169, 185, "Каналы Венис"),
        clip("Malibu-Surfrider Beach-First Point.ogg", "Волны Малибу", 18, 32, "Пляжи Малибу", "Мыс Дьюм", "Лео-Каррильо"),
        clip(HIGHWAY_1, "Дорога вдоль Малибу", 56, 74, "Пляжи Малибу", "Уилл Роджерс"),
        clip(BACKBONE, "Тропа Бэкбон", 84, 91, "Горы Санта-Моника", "Топанга"),
        clip(BACKBONE, "Горы Санта-Моника", 16, 22, "Горы Санта-Моника", "Малибу-Крик"),
        clip(SAN_ANTONIO, "Облака над Сан-Антонио", 0, 18, "Гора Сан-Антонио"),
        clip(SAN_ANTONIO, "Склоны Сан-Антонио", 30, 48, "Гора Сан-Антонио"),
        clip("Angeles National Forest from Mount Wilson.webm", "Облака над лесом Анджелес", 0, 18, "Лес Анджелес"),
        clip(ROUTE_2, "Дорога в горы Сан-Габриел", 342, 357, "Горы Сан-Габриел", "Лес Анджелес"),
        clip(ROUTE_2, "Вечер в горах Сан-Габриел", 582, 595, "Горы Сан-Габриел"),
        clip(FREEWAY, "Шоссе на закате", 14, 34, "Панорама города"),
        clip(FREEWAY, "Вечерние шоссе", 102, 122, "Панорама города"),
    )

    /** Whether a photo called [caption] can come alive. */
    fun has(caption: String): Boolean = clips.any { caption in it.places }

    private fun clip(file: String, caption: String, start: Int, end: Int, vararg places: String) =
        VideoClip(file, caption, places.toSet(), start, end)
}
