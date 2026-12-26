package app.smradio.ui

/** A point of the globe, degrees: north and east are positive. */
internal data class Place(val lat: Float, val lon: Float)

/** Where a country of [AllCountries] is on the globe: its capital, for Los Angeles the city itself. */
internal val COUNTRY_PLACES: Map<String, Place> = mapOf(
    "la" to Place(34.05f, -118.25f), "au" to Place(-35.3f, 149.1f), "at" to Place(48.2f, 16.4f), "az" to Place(40.4f, 49.9f),
    "ar" to Place(-34.6f, -58.4f), "am" to Place(40.2f, 44.5f), "by" to Place(53.9f, 27.6f), "be" to Place(50.85f, 4.35f),
    "bg" to Place(42.7f, 23.3f), "br" to Place(-15.8f, -47.9f), "gb" to Place(51.5f, -0.1f), "hu" to Place(47.5f, 19.0f),
    "ve" to Place(10.5f, -66.9f), "vn" to Place(21.0f, 105.85f), "de" to Place(52.5f, 13.4f), "gr" to Place(38.0f, 23.7f),
    "ge" to Place(41.7f, 44.8f), "dk" to Place(55.7f, 12.6f), "eg" to Place(30.0f, 31.2f), "il" to Place(32.1f, 34.8f),
    "in" to Place(28.6f, 77.2f), "id" to Place(-6.2f, 106.8f), "ie" to Place(53.35f, -6.3f), "es" to Place(40.4f, -3.7f),
    "it" to Place(41.9f, 12.5f), "kz" to Place(51.2f, 71.4f), "ca" to Place(45.4f, -75.7f), "cn" to Place(39.9f, 116.4f),
    "co" to Place(4.7f, -74.1f), "cu" to Place(23.1f, -82.4f), "kg" to Place(42.9f, 74.6f), "lv" to Place(56.95f, 24.1f),
    "lt" to Place(54.7f, 25.3f), "my" to Place(3.1f, 101.7f), "ma" to Place(34.0f, -6.8f), "mx" to Place(19.4f, -99.1f),
    "ng" to Place(9.1f, 7.4f), "nl" to Place(52.4f, 4.9f), "nz" to Place(-41.3f, 174.8f), "no" to Place(59.9f, 10.75f),
    "ae" to Place(24.5f, 54.4f), "pk" to Place(33.7f, 73.1f), "pe" to Place(-12.0f, -77.0f), "pl" to Place(52.2f, 21.0f),
    "pt" to Place(38.7f, -9.1f), "ru" to Place(55.75f, 37.6f), "ro" to Place(44.4f, 26.1f), "sa" to Place(24.7f, 46.7f),
    "rs" to Place(44.8f, 20.5f), "sg" to Place(1.35f, 103.8f), "sk" to Place(48.15f, 17.1f), "si" to Place(46.05f, 14.5f),
    "us" to Place(38.9f, -77.0f), "th" to Place(13.75f, 100.5f), "tr" to Place(39.9f, 32.85f), "uz" to Place(41.3f, 69.2f),
    "ua" to Place(50.45f, 30.5f), "ph" to Place(14.6f, 121.0f), "fi" to Place(60.2f, 24.9f), "fr" to Place(48.85f, 2.35f),
    "hr" to Place(45.8f, 16.0f), "cz" to Place(50.1f, 14.4f), "cl" to Place(-33.45f, -70.7f), "ch" to Place(46.95f, 7.45f),
    "se" to Place(59.3f, 18.1f), "ee" to Place(59.4f, 24.75f), "za" to Place(-25.75f, 28.2f), "kr" to Place(37.55f, 127.0f),
    "jp" to Place(35.7f, 139.7f),
)
