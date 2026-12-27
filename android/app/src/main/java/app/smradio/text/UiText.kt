package app.smradio.text

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes

/**
 * Text made by logic (ViewModels, the recorder, data classes) without a Context: a string resource with
 * arguments, a ready string (station names, server errors) or several parts joined. Screens turn it into a
 * string with [asString], services and other Android classes with [resolve] and a Context.
 */
sealed interface UiText {
    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText
    /** a country by its id, called as the interface calls it */
    data class Country(val id: String) : UiText
    /** [n] of something: the word changes with the number */
    data class Count(@PluralsRes val id: Int, val n: Int) : UiText
    data class Raw(val text: String) : UiText
    data class Join(val parts: List<UiText>, val separator: String = " ") : UiText

    /** [get] turns a resource id and its already resolved arguments into text, [count] a number with its word. */
    fun resolve(count: (Int, Int) -> String = { _, n -> "$n" }, get: (Int, Array<Any>) -> String): String = when (this) {
        is Country -> CountryNames.of(id) { get(it, emptyArray()) }
        is Count -> count(id, n)
        is Raw -> text
        is Res -> get(id, args.map { if (it is UiText) it.resolve(count, get) else it }.toTypedArray())
        is Join -> parts.map { it.resolve(count, get) }.filter { it.isNotEmpty() }.joinToString(separator)
    }

    companion object {
        fun res(@StringRes id: Int, vararg args: Any): UiText = Res(id, args.toList())
    }
}
