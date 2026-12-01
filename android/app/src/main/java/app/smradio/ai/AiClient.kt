package app.smradio.ai

import app.smradio.R
import app.smradio.data.UserError
import app.smradio.text.UiText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Asks one service. Implemented over OkHttp; a fake in tests. */
interface AiAsk {
    suspend fun ask(profile: AiProfile, system: String, user: String, deep: Boolean): AiAnswer
}

/**
 * Talks to the services over HTTP. Its own client: answers take tens of seconds (the model writes the whole text,
 * a web search adds more), so the short timeouts and the station proxy fallback of the app's client do not fit.
 */
class HttpAiAsk(private val http: OkHttpClient) : AiAsk {
    override suspend fun ask(profile: AiProfile, system: String, user: String, deep: Boolean): AiAnswer = withContext(Dispatchers.IO) {
        val base = profile.baseUrl.trim().trimEnd('/')
        if (base.isEmpty()) throw UserError(UiText.res(R.string.ai_no_address), "no base url")
        if (profile.apiKey.isBlank()) throw UserError(UiText.res(R.string.ai_no_key), "no key")
        val model = if (deep) profile.deep else profile.model
        val claude = AiKinds.anthropic(profile)
        val body = if (claude) AiWire.anthropicBody(model, system, user, deep)
        else AiWire.openAiBody(profile.kind, model, system, user, deep)
        val request = Request.Builder()
            .url(if (claude) "$base/messages" else "$base/chat/completions")
            .post(body.toRequestBody(JSON))
            .apply {
                if (claude) {
                    header("x-api-key", profile.apiKey.trim())
                    header("anthropic-version", "2023-06-01")
                } else {
                    header("Authorization", "Bearer ${profile.apiKey.trim()}")
                }
                if (profile.kind == AiKinds.OPENROUTER) {
                    header("HTTP-Referer", "https://github.com/DT5GEN/LARadio")
                    header("X-Title", "Santa Monica Radio")
                }
            }
            .build()
        http.newCall(request).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) {
                val why = AiWire.error(text) ?: text.take(200)
                val res = when (r.code) {
                    401, 403 -> R.string.ai_bad_key
                    402 -> R.string.ai_no_credits
                    404 -> R.string.ai_no_model
                    429 -> R.string.ai_limit
                    else -> R.string.ai_http
                }
                throw UserError(UiText.res(res, r.code, why), "HTTP ${r.code}: $why")
            }
            val answer = if (claude) AiWire.parseAnthropic(text) else AiWire.parseOpenAi(text)
            if (answer.text.isBlank()) throw UserError(UiText.res(R.string.ai_empty), "empty answer")
            answer
        }
    }

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
