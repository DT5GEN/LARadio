package app.smradio.ai

/** Asks one service. Implemented over OkHttp in the app ([HttpAiAsk]); a fake in tests. */
interface AiAsk {
    suspend fun ask(profile: AiProfile, system: String, user: String, deep: Boolean): AiAnswer
}
