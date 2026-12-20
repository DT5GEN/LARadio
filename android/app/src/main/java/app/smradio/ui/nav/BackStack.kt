package app.smradio.ui.nav

/** A screen above the home screen. */
sealed interface Destination {
    data class Genre(val id: String) : Destination
    data object Eq : Destination
    data object Settings : Destination
    data object Recordings : Destination
    data object Schedule : Destination
    data object Countries : Destination
    data object Log : Destination
    /** hidden routing screen (seven taps on the version line) */
    data object Proxy : Destination
    data object CountryRules : Destination
    data object Car : Destination
    data object CarRecordings : Destination
    /** lyrics of the song that plays */
    data object Lyrics : Destination
    /** starred lyrics and the search in the lyrics database */
    data object SavedLyrics : Destination
    /** a text opened from the saved list or the search */
    data object LyricsReader : Destination
    /** the keys of the AI services (settings, the window on the lyrics page, the hidden routing screen) */
    data object AiServices : Destination
    /** the week ahead (hold the weather in the corner) */
    data object Forecast : Destination
    /** hidden: a hand-set weather for the glass */
    data object WeatherTest : Destination
}

/**
 * Immutable back stack of [Destination]s; empty = home screen. Plain Kotlin so it is unit-tested and saved with
 * the activity state as text ([encode] / [decode]), surviving process death.
 */
data class BackStack(val entries: List<Destination> = emptyList()) {
    val top: Destination? get() = entries.lastOrNull()
    val canGoBack: Boolean get() = entries.isNotEmpty()
    val inCar: Boolean get() = Destination.Car in entries
    /** the hidden menu is open below this screen */
    val inHidden: Boolean get() = Destination.Proxy in entries
    /** id of the genre list currently open under the overlays, if any */
    val genre: String? get() = entries.filterIsInstance<Destination.Genre>().lastOrNull()?.id

    /** A lyrics page replaces the one already in the stack: an old text must not come back over the new one. */
    fun open(d: Destination): BackStack {
        if (top == d) return this
        val base = if (d.isLyricsPage) entries.filterNot { it.isLyricsPage } else entries
        return BackStack(base + d)
    }

    private val Destination.isLyricsPage get() = this == Destination.Lyrics || this == Destination.LyricsReader

    fun back(): BackStack = if (entries.isEmpty()) this else BackStack(entries.dropLast(1))

    fun withoutGenres(): BackStack = BackStack(entries.filterNot { it is Destination.Genre })

    fun encode(): String = entries.joinToString("\n") { token(it) }

    companion object {
        private const val GENRE = "genre:"
        private val simple: Map<String, Destination> = listOf(
            Destination.Eq, Destination.Settings, Destination.Recordings, Destination.Schedule, Destination.Countries,
            Destination.Log, Destination.Proxy, Destination.CountryRules, Destination.Car, Destination.CarRecordings,
            Destination.Lyrics, Destination.SavedLyrics, Destination.LyricsReader, Destination.AiServices, Destination.Forecast, Destination.WeatherTest,
        ).associateBy { it.toString().lowercase() }

        private fun token(d: Destination): String = when (d) {
            is Destination.Genre -> GENRE + d.id
            else -> d.toString().lowercase()
        }

        fun decode(text: String): BackStack = BackStack(
            text.lines().filter { it.isNotEmpty() }.mapNotNull { t ->
                if (t.startsWith(GENRE)) Destination.Genre(t.removePrefix(GENRE)) else simple[t]
            }
        )
    }
}
