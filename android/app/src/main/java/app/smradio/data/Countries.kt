package app.smradio.data

/** [name] is English; the names in the language of the interface are in the resources (CountryNames). */
data class Country(val code: String, val name: String)

/** Countries the user can pick (up to 3 tabs on the main screen). Stations come from Radio Browser, see CountrySync. */
val COUNTRIES: List<Country> = listOf(
    Country("US", "United States"), Country("GB", "United Kingdom"),
    Country("DE", "Germany"), Country("FR", "France"), Country("ES", "Spain"),
    Country("IT", "Italy"), Country("PT", "Portugal"), Country("NL", "Netherlands"),
    Country("BE", "Belgium"), Country("CH", "Switzerland"), Country("AT", "Austria"),
    Country("SE", "Sweden"), Country("NO", "Norway"), Country("DK", "Denmark"),
    Country("FI", "Finland"), Country("IE", "Ireland"), Country("PL", "Poland"),
    Country("CZ", "Czechia"), Country("SK", "Slovakia"), Country("HU", "Hungary"),
    Country("RO", "Romania"), Country("BG", "Bulgaria"), Country("GR", "Greece"),
    Country("RS", "Serbia"), Country("HR", "Croatia"), Country("SI", "Slovenia"),
    Country("TR", "Turkey"), Country("UA", "Ukraine"), Country("RU", "Russia"),
    Country("BY", "Belarus"), Country("KZ", "Kazakhstan"), Country("KG", "Kyrgyzstan"),
    Country("UZ", "Uzbekistan"), Country("GE", "Georgia"), Country("AM", "Armenia"),
    Country("AZ", "Azerbaijan"), Country("LV", "Latvia"), Country("LT", "Lithuania"),
    Country("EE", "Estonia"), Country("IL", "Israel"), Country("AE", "UAE"),
    Country("SA", "Saudi Arabia"), Country("EG", "Egypt"), Country("MA", "Morocco"),
    Country("ZA", "South Africa"), Country("NG", "Nigeria"), Country("IN", "India"),
    Country("PK", "Pakistan"), Country("CN", "China"), Country("JP", "Japan"),
    Country("KR", "South Korea"), Country("TH", "Thailand"), Country("VN", "Vietnam"),
    Country("ID", "Indonesia"), Country("PH", "Philippines"), Country("MY", "Malaysia"),
    Country("SG", "Singapore"), Country("AU", "Australia"), Country("NZ", "New Zealand"),
    Country("CA", "Canada"), Country("MX", "Mexico"), Country("BR", "Brazil"),
    Country("AR", "Argentina"), Country("CL", "Chile"), Country("CO", "Colombia"),
    Country("PE", "Peru"), Country("VE", "Venezuela"), Country("CU", "Cuba"),
)

/** Flag emoji from a two-letter country code. */
fun flagOf(code: String): String =
    code.uppercase().take(2).map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")

/** Region entry for a country that is not in the downloaded catalog (yet). */
fun regionOf(id: String): Region? =
    COUNTRIES.find { it.code.equals(id, ignoreCase = true) }
        ?.let { Region(id = id.lowercase(), name = it.name, flag = flagOf(it.code)) }

/** Same genres as catalog/src/build.ts: used when the downloaded catalog lacks a genre that synced stations need. */
val DEFAULT_GENRES: List<Genre> = listOf(
    Genre("hiphop", "Hip-Hop", order = 1, color = "#67ff91"),
    Genre("classic-hiphop", "Classic Hip-Hop", order = 2, color = "#ffd84d"),
    Genre("rnb", "R&B / Soul", order = 3, color = "#ff7ab8"),
    Genre("top40", "Top 40 / Pop", order = 4, color = "#5ad1ff"),
    Genre("latin", "Latin", order = 5, color = "#ff8a3d"),
    Genre("alternative", "Alternative", order = 6, color = "#b48cff"),
    Genre("rock", "Rock", order = 7, color = "#ff5a5a"),
    Genre("classic-hits", "Classic Hits", order = 8, color = "#e5c18b"),
    Genre("jazz", "Jazz", order = 9, color = "#4ca9ff"),
    Genre("classical", "Classical", order = 10, color = "#d9d9ff"),
    Genre("eclectic", "Eclectic & Public", order = 11, color = "#7affd0"),
    Genre("country", "Country", order = 12, color = "#d8a35a"),
    Genre("electronic", "Electronic & Dance", order = 13, color = "#9d7bff"),
    Genre("adult", "Adult Contemporary", order = 14, color = "#ffb0c8"),
    Genre("news", "News & Talk", order = 15, color = "#a8b7ad"),
    Genre("folk", "Folk & Traditional", order = 16, color = "#c9a86a"),
    Genre("schlager", "Dansband & Schlager", order = 17, color = "#ff9ec2"),
)
