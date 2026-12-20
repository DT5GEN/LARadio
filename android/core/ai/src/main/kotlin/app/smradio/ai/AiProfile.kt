package app.smradio.ai

import kotlinx.serialization.Serializable

/**
 * One AI service the user connected: OpenRouter, Z.ai, Claude or any OpenAI-compatible server. [model] answers
 * "the meaning of the song" (cheap or free), [deepModel] the detailed analysis with a web search (empty = [model]).
 * The key lives only on the phone (`filesDir/ai.json`, excluded from backup, like the proxy profiles).
 */
@Serializable
data class AiProfile(
    val id: String,
    val name: String,
    val kind: String,
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    val deepModel: String = "",
    /** [AiRoutes.AUTO] (direct, then through the VPN profiles), [AiRoutes.VPN] or [AiRoutes.DIRECT_ONLY] */
    val route: String = AiRoutes.AUTO,
) {
    val deep: String get() = deepModel.ifBlank { model }
}

/** The services in the order they are tried: the first that answers wins (see [AiFallback]). */
@Serializable
data class AiConfig(
    val profiles: List<AiProfile> = emptyList(),
    /** the route new services get ("one route for all" on the screen) */
    val route: String = AiRoutes.AUTO,
    /** an answer opens by itself when ready (otherwise its button glows and a tap opens it) */
    val autoOpen: Boolean = false,
)

/** What the app knows about each kind of service: where it lives, how to talk to it and sensible models. */
object AiKinds {
    const val GEMINI = "gemini"
    const val OPENROUTER = "openrouter"
    const val ZAI = "zai"
    const val CLAUDE = "claude"
    const val OPENAI = "openai"

    /** [keyPage]: where its keys are made; [spare]: models tried when the chosen one is busy or gone (free models are often overloaded) */
    data class Kind(val id: String, val label: String, val baseUrl: String, val model: String, val deepModel: String, val keyPage: String = "", val spare: List<String> = emptyList())

    val ALL = listOf(
        // "openrouter/free" picks a free model that is up right now (free models come and go). The first one is offered to the listener:
        // Gemini is not available in Russia and Ukraine (D-175)
        Kind(OPENROUTER, "OpenRouter", "https://openrouter.ai/api/v1", "openrouter/free", "openrouter/free", keyPage = "https://openrouter.ai/settings/keys"),
        // Google's OpenAI-compatible address; "latest" follows the current Flash model, free within the limits
        Kind(
            GEMINI, "Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", "gemini-flash-latest", "gemini-flash-latest",
            keyPage = "https://aistudio.google.com/apikey", spare = listOf("gemini-3.8-flash", "gemini-3.5-flash-lite"),
        ),
        Kind(ZAI, "Z.ai", "https://api.z.ai/api/paas/v4", "glm-4.7-flash", "glm-4.7-flash", keyPage = "https://z.ai/manage-apikey/apikey-list", spare = listOf("glm-4.5-flash")),
        Kind(CLAUDE, "Claude", "https://api.anthropic.com/v1", "claude-haiku-5-5", "claude-sonnet-5-5", keyPage = "https://platform.claude.com/settings/keys"),
        Kind(OPENAI, "OpenAI-совместимый", "", "", ""),
    )

    fun of(id: String): Kind = ALL.firstOrNull { it.id == id } ?: ALL.last()

    /** Claude speaks its own API; everything else the OpenAI chat completions one. */
    fun anthropic(p: AiProfile) = p.kind == CLAUDE
}
