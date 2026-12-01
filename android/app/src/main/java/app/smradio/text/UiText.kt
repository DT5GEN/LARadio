package app.smradio.text

import androidx.annotation.StringRes

/**
 * Text made by logic (ViewModels, the recorder, data classes) without a Context: a string resource with
 * arguments, a ready string (station names, server errors) or several parts joined. Screens turn it into a
 * string with [asString], services and other Android classes with [resolve] and a Context.
 */
sealed interface UiText {
    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText
    data class Raw(val text: String) : UiText
    data class Join(val parts: List<UiText>, val separator: String = " ") : UiText

    /** [get] turns a resource id and its already resolved arguments into text. */
    fun resolve(get: (Int, Array<Any>) -> String): String = when (this) {
        is Raw -> text
        is Res -> get(id, args.map { if (it is UiText) it.resolve(get) else it }.toTypedArray())
        is Join -> parts.map { it.resolve(get) }.filter { it.isNotEmpty() }.joinToString(separator)
    }

    companion object {
        fun res(@StringRes id: Int, vararg args: Any): UiText = Res(id, args.toList())
    }
}
