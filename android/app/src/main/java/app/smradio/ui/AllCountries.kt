package app.smradio.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.smradio.R
import app.smradio.data.COUNTRIES
import app.smradio.data.flagOf
import app.smradio.text.Language
import app.smradio.text.countryName
import app.smradio.text.language
import app.smradio.text.speaking
import java.text.Collator

/** All the countries there are to choose from in the language of the interface: Los Angeles, then by the alphabet. */
internal class AllCountries(val entries: List<Entry>, private val listed: String) {
    /** [also]: the names it is found by beside its own */
    data class Entry(val id: String, val flag: String, val name: String, val also: List<String>)

    /** as the old list has them: Los Angeles is a list of ours, not a country */
    val inList: List<Entry> = entries.map { if (it.id == "la") it.copy(name = listed) else it }

    fun name(id: String): String = entries.find { it.id == id }?.name ?: id

    /** Those with [query] in the name in the interface, in Russian or in English; an empty query gives all. */
    fun find(query: String): List<Entry> = query.trim().let { q -> entries.filter { e -> e.name.contains(q, ignoreCase = true) || e.also.any { it.contains(q, ignoreCase = true) } } }

    companion object {
        private var made: Pair<Language, AllCountries>? = null

        @Synchronized
        fun of(context: Context): AllCountries {
            val language = Language.of(context)
            made?.let { (l, all) -> if (l == language) return all }
            val russian = context.speaking(Language.RU)
            fun entry(id: String, flag: String, english: String) = Entry(id, flag, context.countryName(id), listOf(russian.countryName(id), english))
            val order = Collator.getInstance(language.locale)
            val countries = COUNTRIES.map { entry(it.code.lowercase(), flagOf(it.code), it.name) }.sortedWith(compareBy(order) { it.name })
            return AllCountries(listOf(entry("la", "🇺🇸", "Los Angeles")) + countries, context.getString(R.string.los_angeles_list)).also { made = language to it }
        }
    }
}

@Composable
internal fun rememberAllCountries(): AllCountries {
    val context = LocalContext.current
    return remember(context, language()) { AllCountries.of(context) }
}
