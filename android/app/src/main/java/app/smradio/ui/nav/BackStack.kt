package app.smradio.ui.nav

/** A screen above the home screen. */
sealed interface Destination {
    data class Genre(val id: String) : Destination
    /** a country looked into from the address line, not one of the three of the home screen; its genres */
    data class Guest(val id: String) : Destination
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
    /** any country of the world by the globe and the drum, from the list in the address line */
    data object Globe : Destination
    data object Alarm : Destination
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

    /** the country looked into, under whatever is open over it */
    val guest: String? get() = entries.filterIsInstance<Destination.Guest>().lastOrNull()?.id

    /** A lyrics page replaces the one already in the stack: an old text must not come back over the new one. */
    fun open(d: Destination): BackStack {
        if (top == d) return this
        val base = if (d.isLyricsPage) entries.filterNot { it.isLyricsPage } else entries
        return BackStack(base + d)
    }

    /** The button of a screen: opens it, and pressed again closes it with all that lies over it (D-215). */
    fun toggle(d: Destination): BackStack = if (d in entries) BackStack(entries.takeWhile { it != d }) else open(d)

    /** the car screen itself is shown, not its recordings or the forecast */
    val carScreen: Boolean get() = inCar && (top == Destination.Car || top == Destination.Lyrics)
    /** the lyrics are open in the car: their page lies over [Destination.Car] in the stack */
    val carText: Boolean get() = inCar && Destination.Lyrics in entries.drop(entries.indexOf(Destination.Car))

    /**
     * The way into the car and out of it ([leaveCar]) changes the size only, what is open stays open: lyrics on the
     * screen go on in big letters, and so does a text opened to be read if its song sounds ([readerSounds]).
     */
    fun openCar(readerSounds: Boolean = false): BackStack {
        val text = top == Destination.Lyrics || (top == Destination.LyricsReader && readerSounds)
        val car = open(Destination.Car)
        return if (text) car.open(Destination.Lyrics) else car
    }

    /** Lyrics closed in the car are closed everywhere: they do not come back on the way out. */
    fun showCarText(on: Boolean): BackStack =
        if (on) open(Destination.Lyrics) else BackStack(entries - Destination.Lyrics)

    fun leaveCar(): BackStack {
        if (!inCar) return this
        val under = BackStack(entries.takeWhile { it != Destination.Car })
        return if (carText) under.open(Destination.Lyrics) else under
    }

    private val Destination.isLyricsPage get() = this == Destination.Lyrics || this == Destination.LyricsReader

    fun back(): BackStack = if (entries.isEmpty()) this else BackStack(entries.dropLast(1))

    fun withoutGenres(): BackStack = BackStack(entries.filterNot { it is Destination.Genre })

    /** Another genre in the place of the open one: back leads where it led before. */
    fun changeGenre(id: String): BackStack {
        val at = entries.indexOfLast { it is Destination.Genre }
        return if (at < 0) this else BackStack(entries.toMutableList().also { it[at] = Destination.Genre(id) })
    }

    /** The guest country goes under the open genre: back leads to its genres, then home. */
    fun openGuest(id: String): BackStack {
        val rest = leaveGuest().entries
        val at = rest.indexOfFirst { it is Destination.Genre }.let { if (it < 0) rest.size else it }
        return BackStack(rest.take(at) + Destination.Guest(id) + rest.drop(at))
    }

    fun leaveGuest(): BackStack = BackStack(entries.filterNot { it is Destination.Guest })

    /** The way to the open screen: only the screens it belongs to, not every one it was opened over. */
    val way: List<Destination> get() {
        val way = ArrayDeque<Destination>()
        for (at in entries.lastIndex downTo 1) if (entries[at - 1] in PARENTS[entries[at]].orEmpty()) way.addFirst(entries[at - 1]) else break
        return way
    }

    fun goTo(d: Destination): BackStack = if (d in entries) BackStack(entries.take(entries.lastIndexOf(d) + 1)) else this

    fun home(): BackStack = BackStack()

    fun encode(): String = entries.joinToString("\n") { token(it) }

    companion object {
        private const val GENRE = "genre:"
        private const val GUEST = "guest:"
        private val PARENTS: Map<Destination, Set<Destination>> = mapOf(
            Destination.Countries to setOf(Destination.Settings), Destination.Alarm to setOf(Destination.Settings), Destination.Log to setOf(Destination.Settings), Destination.Proxy to setOf(Destination.Settings),
            Destination.AiServices to setOf(Destination.Settings, Destination.Proxy), Destination.CountryRules to setOf(Destination.Proxy),
            Destination.WeatherTest to setOf(Destination.Proxy), Destination.Schedule to setOf(Destination.Recordings), Destination.SavedLyrics to setOf(Destination.Recordings),
        )
        private val simple: Map<String, Destination> = listOf(
            Destination.Eq, Destination.Settings, Destination.Recordings, Destination.Schedule, Destination.Countries,
            Destination.Log, Destination.Proxy, Destination.CountryRules, Destination.Car, Destination.CarRecordings,
            Destination.Lyrics, Destination.SavedLyrics, Destination.LyricsReader, Destination.AiServices, Destination.Forecast, Destination.WeatherTest,
            Destination.Globe, Destination.Alarm,
        ).associateBy { it.toString().lowercase() }

        private fun token(d: Destination): String = when (d) {
            is Destination.Genre -> GENRE + d.id
            is Destination.Guest -> GUEST + d.id
            else -> d.toString().lowercase()
        }

        fun decode(text: String): BackStack = BackStack(
            text.lines().filter { it.isNotEmpty() }.mapNotNull { t ->
                if (t.startsWith(GENRE)) Destination.Genre(t.removePrefix(GENRE)) else if (t.startsWith(GUEST)) Destination.Guest(t.removePrefix(GUEST)) else simple[t]
            }
        )
    }
}
