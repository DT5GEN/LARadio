package app.smradio.ai

import app.smradio.lyrics.Translator

/**
 * Lyrics translated by the connected AI services: by meaning and style (slang, idioms, rap wordplay) instead of word
 * by word, keeping the lines so a translated paragraph still lies line by line under the original. Several
 * paragraphs go in one request, joined by a [MARK] line (one request for "the whole song", not one per paragraph).
 */
class AiTranslator(
    private val profiles: () -> List<AiProfile>,
    private val ai: AiAsk,
    private val fallback: AiFallback = AiFallback(),
) : Translator {
    val ready: Boolean get() = profiles().isNotEmpty()

    override suspend fun translate(text: String, to: String): String = translateMany(listOf(text), to).first()

    override suspend fun translateMany(texts: List<String>, to: String): List<String> {
        val lang = SongPrompts.languageName(to)
        val system = """
            You translate song lyrics into $lang for a listener learning the original language. Translate the meaning
            and the style the way a native $lang speaker would say it: slang, idioms and wordplay by their sense, not
            word for word; keep names, brands and places. Keep exactly the same lines: line N of the translation is line
            N of the original. Lines that consist only of $MARK stay as they are. Reply with the translation only, no
            comments, no quotes.
        """.trimIndent()
        val (_, answer) = fallback.first(profiles()) { ai.ask(it, system, join(texts), deep = false) }
        return split(answer.text, texts.size) ?: throw java.io.IOException("the translation came back without its paragraph marks")
    }

    companion object {
        const val MARK = "@@@"

        fun join(texts: List<String>) = texts.joinToString("\n$MARK\n")

        /** The answer cut back into [n] paragraphs; null when the marks got lost. */
        fun split(answer: String, n: Int): List<String>? {
            val lines = answer.trim().lines().filterNot { it.trim().startsWith("```") }
            val parts = ArrayList<String>()
            val cur = ArrayList<String>()
            for (l in lines) {
                if (l.trim() == MARK) { parts += cur.joinToString("\n").trim(); cur.clear() } else cur += l
            }
            parts += cur.joinToString("\n").trim()
            return parts.takeIf { it.size == n }?.map { p -> p.lines().filter { it.isNotBlank() }.joinToString("\n") }
        }
    }
}

/** On the phone (ML Kit, offline) or by an AI service, as chosen on the lyrics page. */
class SwitchingTranslator(private val device: Translator, private val ai: Translator, private val useAi: () -> Boolean) : Translator {
    override suspend fun translate(text: String, to: String) = (if (useAi()) ai else device).translate(text, to)
    override suspend fun translateMany(texts: List<String>, to: String) = (if (useAi()) ai else device).translateMany(texts, to)
}
