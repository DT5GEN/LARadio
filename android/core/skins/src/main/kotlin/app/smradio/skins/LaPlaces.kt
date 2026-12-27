package app.smradio.skins

/**
 * A place whose photos are found by its [categories] on Wikimedia Commons; [caption] is written on the polaroid.
 * [quality]: only the photos Commons named quality images, of its one category and those inside.
 */
data class PhotoPlace(val caption: String, val categories: List<String>, val country: String = LOS_ANGELES, val quality: Boolean = false) {
    /** Los Angeles was alone before 0.7.0: its keys have no country */
    val key: String get() = if (country == LOS_ANGELES) categories.first() else "$country/${categories.first()}"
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
        place("Leo Carrillo", "Leo Carrillo State Park"),
        place("Point Dume", "Point Dume State Beach", "Robert H. Meyer Memorial State Beach"),
        place("Malibu Beaches", "Beaches of Malibu, California", "Zuma Beach"),
        place("Will Rogers", "Will Rogers State Beach"),
        place("Palisades Park", "Palisades Park (Santa Monica)"),
        place("Santa Monica Pier", "Santa Monica Pier"),
        place("Santa Monica Beach", "Beaches of Santa Monica, California"),
        place("Venice Beach", "Venice Beach County Park"),
        place("Venice Canals", "Venice Canal Historic District"),
        place("Marina del Rey", "Marina del Rey, California"),
        place("Manhattan Beach", "Manhattan Beach Pier"),
        place("Hermosa Beach", "Hermosa Beach Pier"),
        place("Point Vicente", "Point Vicente Lighthouse", "Point Vicente Light Station"),
        place("Point Fermin Light", "Point Fermin Light"),
        place("San Pedro Bridge", "Vincent Thomas Bridge"),
        place("Long Beach", "Beaches of Long Beach, California", "Long Beach, California skylines"),
        // hills and mountains
        place("Malibu Creek", "Malibu Creek State Park"),
        place("Topanga", "Topanga State Park"),
        place("Santa Monica Mountains", "Santa Monica Mountains", "Santa Monica Mountains National Recreation Area"),
        place("Runyon Canyon", "Runyon Canyon Park"),
        place("Griffith Park", "Griffith Park"),
        place("The Observatory", "Griffith Observatory"),
        place("San Gabriel Mountains", "San Gabriel Mountains"),
        place("Angeles Forest", "Angeles National Forest"),
        place("Mount San Antonio", "Mount San Antonio"),
        place("Vasquez Rocks", "Vasquez Rocks Natural Area Park"),
        place("Poppy Fields", "Antelope Valley California Poppy Reserve"),
        // the city
        place("City Panorama", "Los Angeles skylines"),
        place("City at Night", "Los Angeles night skylines"),
        place("LA Sunset", "Sunsets of Los Angeles"),
        place("Echo Park", "Echo Park Lake"),
        place("Los Angeles River", "Los Angeles River"),
        place("Pasadena Bridge", "Colorado Street Bridge (Pasadena, California)"),
        place("The Arboretum", "Los Angeles County Arboretum and Botanic Garden"),
    )
}
