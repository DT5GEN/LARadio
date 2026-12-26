package app.smradio.ai

import app.smradio.lyrics.Song

/**
 * What the app asks about a song. "The meaning" — a short essay of 10–15 sentences from what the model knows, no
 * search. "The detailed analysis" — with a web search, and the answer keeps apart what the author said (with
 * links), what others write, and the model's own reading, so it is clear what is fact and what is opinion. Both
 * answer in the language the user reads (the translation language), and explain the hard lines for a learner.
 */
object SongPrompts {
    /** Lyrics sent along are cut to this many characters: enough to know the song, not a whole book. */
    const val MAX_LYRICS = 6000

    enum class Kind(val id: String) { GIST("gist"), DEEP("deep") }

    private val LANGUAGES = mapOf(
        "ru" to "Russian", "en" to "English", "uk" to "Ukrainian", "es" to "Spanish", "de" to "German", "fr" to "French",
        "it" to "Italian", "pt" to "Portuguese", "pl" to "Polish", "tr" to "Turkish", "zh" to "Chinese", "ja" to "Japanese", "ko" to "Korean", "kk" to "Kazakh",
    )

    fun languageName(code: String) = LANGUAGES[code] ?: "Russian"

    fun system(kind: Kind, language: String): String {
        val lang = languageName(language)
        return when (kind) {
            Kind.GIST -> """
                You explain songs to a listener who is learning the song's language. Answer in $lang only.
                Write 10 to 15 sentences of plain prose (no lists, no headings): what the song is about, the story or
                situation, the feelings, the key images and what they stand for, and when it fits, the time and place
                it came from. If you are not sure about a fact (year, the author's intent), say so instead of inventing.
                If you do not know this song, say it in one sentence and describe only what the lyrics themselves say.
            """.trimIndent()
            Kind.DEEP -> """
                You are a careful music journalist. Search the web for interviews, liner notes, articles and reliable
                discussions of this song. Answer in $lang only, in Markdown with these sections:
                ## What the author said — only what the artist or songwriters actually said about the song, each claim
                with its source; if nothing was found, say so.
                ## What others write — critics, biographers, notable fan interpretations, with sources; mark disputed points.
                ## Interpretation — your own reading, clearly marked as interpretation, not fact.
                ## History and context — when and how it was written and recorded, the album, what was going on then.
                ## Lines worth understanding — 4 to 8 lines or phrases from the lyrics that are hard for a learner
                (idioms, slang, wordplay, references): the line in the original and what it means.
                Never present a guess as a fact. Do not quote long passages of the lyrics.
            """.trimIndent()
        }
    }

    fun user(song: Song, lyrics: String?): String = buildString {
        append("Song: \"").append(song.title).append("\" by ").append(song.artist).append('.')
        val text = lyrics?.trim().orEmpty()
        if (text.isNotEmpty()) {
            append("\n\nLyrics (for reference):\n")
            append(if (text.length > MAX_LYRICS) text.take(MAX_LYRICS) + "\n…" else text)
        }
    }
}
