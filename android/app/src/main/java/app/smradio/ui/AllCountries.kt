package app.smradio.ui

import app.smradio.data.COUNTRIES
import app.smradio.data.flagOf

/** All the countries there are to choose from, Los Angeles first. */
internal object AllCountries {
    data class Entry(val id: String, val flag: String, val name: String, val english: String)

    val entries: List<Entry> =
        listOf(Entry("la", "🇺🇸", "Лос-Анджелес (подборка)", "Los Angeles")) +
            COUNTRIES.map { Entry(it.code.lowercase(), flagOf(it.code), it.nameRu, it.name) }

    /** Those with [query] in the Russian or the English name; an empty query gives all. */
    fun find(query: String): List<Entry> = query.trim().let { q -> entries.filter { it.name.contains(q, ignoreCase = true) || it.english.contains(q, ignoreCase = true) } }
}
