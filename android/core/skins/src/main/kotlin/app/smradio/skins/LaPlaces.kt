package app.smradio.skins

/** A place whose photos are found by its [categories] on Wikimedia Commons; [caption] is written on the polaroid. */
data class PhotoPlace(val caption: String, val categories: List<String>) {
    val key: String get() = categories.first()
}

/**
 * Places of Los Angeles county with their categories on Wikimedia Commons, checked by looking at the photos they give
 * (docs/PROGRESS.md D-168). Broad categories (the city at night, downtown) bring people and shop signs, and from the
 * Hollywood reservoir the trademarked sign is in view: they are left out.
 */
object LaPlaces {
    private fun place(caption: String, vararg categories: String) = PhotoPlace(caption, categories.toList())

    val all = listOf(
        // beaches and piers, north to south
        place("Лео-Каррильо", "Leo Carrillo State Park"),
        place("Мыс Дьюм", "Point Dume State Beach", "Robert H. Meyer Memorial State Beach"),
        place("Пляжи Малибу", "Beaches of Malibu, California", "Zuma Beach"),
        place("Уилл Роджерс", "Will Rogers State Beach"),
        place("Палисейдс-парк", "Palisades Park (Santa Monica)"),
        place("Пирс Санта-Моники", "Santa Monica Pier"),
        place("Пляж Санта-Моники", "Beaches of Santa Monica, California"),
        place("Венис-Бич", "Venice Beach County Park"),
        place("Каналы Венис", "Venice Canal Historic District"),
        place("Марина-дель-Рей", "Marina del Rey, California"),
        place("Манхэттен-Бич", "Manhattan Beach Pier"),
        place("Хермоса-Бич", "Hermosa Beach Pier"),
        place("Мыс Висенте", "Point Vicente Lighthouse", "Point Vicente Light Station"),
        place("Маяк Пойнт-Фермин", "Point Fermin Light"),
        place("Мост Сан-Педро", "Vincent Thomas Bridge"),
        place("Лонг-Бич", "Beaches of Long Beach, California", "Long Beach, California skylines"),
        // hills and mountains
        place("Малибу-Крик", "Malibu Creek State Park"),
        place("Топанга", "Topanga State Park"),
        place("Горы Санта-Моника", "Santa Monica Mountains", "Santa Monica Mountains National Recreation Area"),
        place("Раньон-каньон", "Runyon Canyon Park"),
        place("Гриффит-парк", "Griffith Park"),
        place("Обсерватория", "Griffith Observatory"),
        place("Горы Сан-Габриел", "San Gabriel Mountains"),
        place("Лес Анджелес", "Angeles National Forest"),
        place("Гора Сан-Антонио", "Mount San Antonio"),
        place("Скалы Васкес", "Vasquez Rocks Natural Area Park"),
        place("Маковые поля", "Antelope Valley California Poppy Reserve"),
        // the city
        place("Панорама города", "Los Angeles skylines"),
        place("Ночной город", "Los Angeles night skylines"),
        place("Закат в ЛА", "Sunsets of Los Angeles"),
        place("Эхо-парк", "Echo Park Lake"),
        place("Река Лос-Анджелес", "Los Angeles River"),
        place("Мост в Пасадене", "Colorado Street Bridge (Pasadena, California)"),
        place("Дендрарий", "Los Angeles County Arboretum and Botanic Garden"),
    )
}
