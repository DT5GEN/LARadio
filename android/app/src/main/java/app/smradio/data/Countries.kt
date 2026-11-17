package app.smradio.data

data class Country(val code: String, val nameRu: String, val name: String)

/** Countries the user can pick (up to 3 tabs on the main screen). Stations come from Radio Browser, see CountrySync. */
val COUNTRIES: List<Country> = listOf(
    Country("US", "США (вся страна)", "United States"), Country("GB", "Великобритания", "United Kingdom"),
    Country("DE", "Германия", "Germany"), Country("FR", "Франция", "France"), Country("ES", "Испания", "Spain"),
    Country("IT", "Италия", "Italy"), Country("PT", "Португалия", "Portugal"), Country("NL", "Нидерланды", "Netherlands"),
    Country("BE", "Бельгия", "Belgium"), Country("CH", "Швейцария", "Switzerland"), Country("AT", "Австрия", "Austria"),
    Country("SE", "Швеция", "Sweden"), Country("NO", "Норвегия", "Norway"), Country("DK", "Дания", "Denmark"),
    Country("FI", "Финляндия", "Finland"), Country("IE", "Ирландия", "Ireland"), Country("PL", "Польша", "Poland"),
    Country("CZ", "Чехия", "Czechia"), Country("SK", "Словакия", "Slovakia"), Country("HU", "Венгрия", "Hungary"),
    Country("RO", "Румыния", "Romania"), Country("BG", "Болгария", "Bulgaria"), Country("GR", "Греция", "Greece"),
    Country("RS", "Сербия", "Serbia"), Country("HR", "Хорватия", "Croatia"), Country("SI", "Словения", "Slovenia"),
    Country("TR", "Турция", "Turkey"), Country("UA", "Украина", "Ukraine"), Country("RU", "Россия", "Russia"),
    Country("BY", "Беларусь", "Belarus"), Country("KZ", "Казахстан", "Kazakhstan"), Country("KG", "Кыргызстан", "Kyrgyzstan"),
    Country("UZ", "Узбекистан", "Uzbekistan"), Country("GE", "Грузия", "Georgia"), Country("AM", "Армения", "Armenia"),
    Country("AZ", "Азербайджан", "Azerbaijan"), Country("LV", "Латвия", "Latvia"), Country("LT", "Литва", "Lithuania"),
    Country("EE", "Эстония", "Estonia"), Country("IL", "Израиль", "Israel"), Country("AE", "ОАЭ", "UAE"),
    Country("SA", "Саудовская Аравия", "Saudi Arabia"), Country("EG", "Египет", "Egypt"), Country("MA", "Марокко", "Morocco"),
    Country("ZA", "ЮАР", "South Africa"), Country("NG", "Нигерия", "Nigeria"), Country("IN", "Индия", "India"),
    Country("PK", "Пакистан", "Pakistan"), Country("CN", "Китай", "China"), Country("JP", "Япония", "Japan"),
    Country("KR", "Южная Корея", "South Korea"), Country("TH", "Таиланд", "Thailand"), Country("VN", "Вьетнам", "Vietnam"),
    Country("ID", "Индонезия", "Indonesia"), Country("PH", "Филиппины", "Philippines"), Country("MY", "Малайзия", "Malaysia"),
    Country("SG", "Сингапур", "Singapore"), Country("AU", "Австралия", "Australia"), Country("NZ", "Новая Зеландия", "New Zealand"),
    Country("CA", "Канада", "Canada"), Country("MX", "Мексика", "Mexico"), Country("BR", "Бразилия", "Brazil"),
    Country("AR", "Аргентина", "Argentina"), Country("CL", "Чили", "Chile"), Country("CO", "Колумбия", "Colombia"),
    Country("PE", "Перу", "Peru"), Country("VE", "Венесуэла", "Venezuela"), Country("CU", "Куба", "Cuba"),
).sortedBy { it.nameRu }

/** Flag emoji from a two-letter country code. */
fun flagOf(code: String): String =
    code.uppercase().take(2).map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")

/** Region entry for a country that is not in the downloaded catalog (yet). */
fun regionOf(id: String): Region? =
    COUNTRIES.find { it.code.equals(id, ignoreCase = true) }
        ?.let { Region(id = id.lowercase(), name = it.name, nameRu = it.nameRu, flag = flagOf(it.code)) }

/** Same genres as catalog/src/build.ts: used when the downloaded catalog lacks a genre that synced stations need. */
val DEFAULT_GENRES: List<Genre> = listOf(
    Genre("hiphop", "Hip-Hop", "Хип-хоп", 1, "#67ff91"),
    Genre("classic-hiphop", "Classic Hip-Hop", "Олдскул", 2, "#ffd84d"),
    Genre("rnb", "R&B / Soul", "R&B / Соул", 3, "#ff7ab8"),
    Genre("top40", "Top 40 / Pop", "Поп / Хиты", 4, "#5ad1ff"),
    Genre("latin", "Latin", "Латино", 5, "#ff8a3d"),
    Genre("alternative", "Alternative", "Альтернатива", 6, "#b48cff"),
    Genre("rock", "Rock", "Рок", 7, "#ff5a5a"),
    Genre("classic-hits", "Classic Hits", "Хиты 70–90-х", 8, "#e5c18b"),
    Genre("jazz", "Jazz", "Джаз", 9, "#4ca9ff"),
    Genre("classical", "Classical", "Классика", 10, "#d9d9ff"),
    Genre("eclectic", "Eclectic & Public", "Независимое", 11, "#7affd0"),
    Genre("country", "Country", "Кантри", 12, "#d8a35a"),
    Genre("electronic", "Electronic & Dance", "Электроника", 13, "#9d7bff"),
    Genre("adult", "Adult Contemporary", "Лёгкая музыка", 14, "#ffb0c8"),
    Genre("news", "News & Talk", "Новости", 15, "#a8b7ad"),
    Genre("folk", "Folk & Traditional", "Фолк и традиции", 16, "#c9a86a"),
    Genre("schlager", "Dansband & Schlager", "Шлягер и данс-банд", 17, "#ff9ec2"),
)
