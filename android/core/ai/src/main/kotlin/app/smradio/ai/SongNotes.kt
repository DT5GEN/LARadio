package app.smradio.ai

import app.smradio.lyrics.Song

/**
 * "The meaning of the song" and "the detailed analysis": asks the connected services in turn ([AiFallback]) and
 * returns the first answer. The screens use only this, so the services can later be replaced by the app's own
 * server (a subscription) without touching them.
 */
interface SongExplainer {
    val ready: Boolean
    suspend fun explain(kind: SongPrompts.Kind, song: Song, lyrics: String?, language: String): SongNote
}

class AiSongExplainer(
    private val profiles: () -> List<AiProfile>,
    private val ai: AiAsk,
    private val fallback: AiFallback = AiFallback(),
    private val now: () -> Long = System::currentTimeMillis,
) : SongExplainer {
    override val ready: Boolean get() = profiles().isNotEmpty()

    override suspend fun explain(kind: SongPrompts.Kind, song: Song, lyrics: String?, language: String): SongNote {
        val deep = kind == SongPrompts.Kind.DEEP
        val system = SongPrompts.system(kind, language)
        val user = SongPrompts.user(song, lyrics)
        val (p, a) = fallback.first(profiles()) { ai.ask(it, system, user, deep) }
        return SongNote(a.text, a.sources, p.name, if (deep) p.deep else p.model, now())
    }
}
