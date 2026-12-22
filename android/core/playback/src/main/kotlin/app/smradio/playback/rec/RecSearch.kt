package app.smradio.playback.rec

/** The search in the recordings: by the artist and the title, then by the words of the song. */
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

    /**
     * The same, with the words of the songs: [text] is already [plain]. Items found by [fields] alone come first. A
     * query of one or two letters is in every text, so it is looked for in the names only.
     */
    fun <T> filter(items: List<T>, query: String, text: (T) -> String?, fields: (T) -> List<String?>): List<T> {
        val named = filter(items, query, fields)
        val words = plain(query).split(SPACES).filter { it.isNotEmpty() }
        if (words.none { it.length >= TEXT_FROM }) return named
        val byName = named.toSet()
        return named + items.filter { item ->
            if (item in byName) return@filter false
            val song = text(item) ?: return@filter false
            val name = fields(item).filterNotNull().joinToString("\n") { plain(it) }
            words.all { it in name || it in song }
        }
    }

    /** The spellings a listener does not tell apart become one: the case, ё and е, the kinds of the apostrophe. */
    fun plain(s: String): String = s.lowercase().replace('ё', 'е').replace('’', '\'').replace('ʼ', '\'').replace('`', '\'')

    private const val TEXT_FROM = 3
    private val SPACES = Regex("\\s+")
}
