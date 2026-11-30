package app.smradio.ui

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

    fun tooManyHint(countryName: String): String =
        "Во вкладках может быть только $MAX страны. Уберите одну из выбранных, чтобы добавить «$countryName»."

    const val LAST_ONE_HINT = "Должна остаться хотя бы одна страна."
}
