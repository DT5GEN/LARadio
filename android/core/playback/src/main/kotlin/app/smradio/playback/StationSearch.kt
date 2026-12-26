package app.smradio.playback

import app.smradio.data.Station

/**
 * Finding a station from a spoken or typed request ("play Power 106", "106.7", "rock"): the
 * voice assistant, Android Auto and other media apps pass the words, not an id. Plain Kotlin.
 * Name, call sign and frequency count most; genre and description less; stations without a stream are skipped.
 */
object StationSearch {
    /** [filler]: words that only say "play something"; [genres]: how each genre is called, in every language of the app */
    class Words(filler: Set<String> = emptySet(), genres: Map<String, List<String>> = emptyMap()) {
        internal val filler = FILLER + filler.map { it.lowercase() }
        internal val genres = genres.mapValues { (_, names) -> names.flatMap(::words) }
    }

    private val FILLER = setOf("play", "listen", "to", "the", "radio", "station", "on", "fm", "am", "please")

    private fun words(s: String): List<String> =
        s.lowercase().replace(Regex("[^\\p{L}\\p{N}.]+"), " ").trim().split(' ').filter { it.isNotEmpty() && it != "." }

    fun best(query: String, stations: List<Station>, known: Words = Words()): Station? {
        val asked = words(query).filter { it !in known.filler }
        if (asked.isEmpty()) return null
        var top: Station? = null
        var topScore = 0
        for (s in stations) {
            if (!s.playable) continue
            val score = score(asked, s, known)
            if (score > topScore) { top = s; topScore = score }
        }
        return top
    }

    private fun score(asked: List<String>, s: Station, known: Words): Int {
        val name = words(s.name)
        val freq = words(s.frequency).filter { it !in known.filler }
        val call = s.callsign?.lowercase()
        val other = words(listOfNotNull(s.description, s.city).joinToString(" ")) + s.genres.flatMap { words(it) + known.genres[it].orEmpty() }
        var score = 0
        if (asked == name) score += 100
        for (w in asked) {
            score += when {
                w == call -> 60
                w in freq -> 50
                w in name -> 30
                name.any { it.startsWith(w) && w.length >= 3 } -> 15
                w in other -> 10
                else -> 0
            }
        }
        // every asked word should be about this station: a single stray match is not enough for a long request
        val matched = asked.count { w -> w == call || w in freq || w in name || w in other || name.any { it.startsWith(w) && w.length >= 3 } }
        return if (matched * 2 < asked.size) 0 else score
    }
}
