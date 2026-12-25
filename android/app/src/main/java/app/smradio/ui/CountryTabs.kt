package app.smradio.ui

import app.smradio.R
import app.smradio.text.UiText

/** Rules of the country tabs on the main screen: at most [MAX], at least one. */
object CountryTabs {
    const val MAX = 3

    sealed interface Toggle {
        data class Changed(val next: List<String>) : Toggle
        data object TooMany : Toggle
        data object LastOne : Toggle
    }

    fun toggle(current: List<String>, id: String): Toggle = when {
        id in current -> if (current.size > 1) Toggle.Changed(current - id) else Toggle.LastOne
        current.size >= MAX -> Toggle.TooMany
        else -> Toggle.Changed(current + id)
    }

    /**
     * [id] joins the countries: at the end while there is room, otherwise in the place of [instead], which the listener
     * names. null: nothing changes, the app does not choose itself.
     */
    fun add(current: List<String>, id: String, instead: String?): List<String>? = when {
        id in current -> null
        instead != null -> if (instead in current) current.map { if (it == instead) id else it } else null
        current.size < MAX -> current + id
        else -> null
    }

    fun tooManyHint(countryName: String): UiText = UiText.res(R.string.countries_too_many, MAX, countryName)

    val LAST_ONE_HINT: UiText = UiText.res(R.string.countries_last_one)
}
