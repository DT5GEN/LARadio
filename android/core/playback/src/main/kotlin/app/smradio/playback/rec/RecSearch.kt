package app.smradio.playback.rec

/**
 * The search in the recordings. What takes part is up to the caller: the artist and the title now, the words of the
 * song can be one more field later.
 */
object RecSearch {
    /** The items whose fields together have every word of [query] in any order; an empty query keeps them all. */
    fun <T> filter(items: List<T>, query: String, fields: (T) -> List<String?>): List<T> {
        val words = plain(query).split(SPACES).filter { it.isNotEmpty() }
        if (words.isEmpty()) return items
        return items.filter { item ->
            // a line break between the fields: a word never matches across two of them
            val text = fields(item).filterNotNull().joinToString("\n") { plain(it) }
            words.all { it in text }
        }
    }

    /** The spellings a listener does not tell apart become one: the case, ё and е, the kinds of the apostrophe. */
    private fun plain(s: String): String = s.lowercase().replace('ё', 'е').replace('’', '\'').replace('ʼ', '\'').replace('`', '\'')

    private val SPACES = Regex("\\s+")
}
