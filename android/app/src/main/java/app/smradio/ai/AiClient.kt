package app.smradio.ai

import app.smradio.R
import app.smradio.data.UserError
import app.smradio.debug.DebugLog
import app.smradio.text.UiText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** Asks one service. Implemented over OkHttp; a fake in tests. */
interface AiAsk {
    suspend fun ask(profile: AiProfile, system: String, user: String, deep: Boolean): AiAnswer
}

/**
 * Talks to the services over HTTP, trying the ways and models of [AiRoutes]. [client] gives the HTTP client for a
 * way ([AiRoutes.DIRECT] or a VPN profile index); answers take tens of seconds, so these clients have long timeouts
 * and no station proxy fallback. [vpnCount] is the number of VPN profiles the user has.
 */
class HttpAiAsk(private val client: (Int) -> OkHttpClient, private val vpnCount: () -> Int) : AiAsk {
    /** per service: the way that answered last; per way: when it last failed by the network (dead VPN profiles) */
    private val lastGood = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val failedAt = java.util.concurrent.ConcurrentHashMap<Int, Long>()

    override suspend fun ask(profile: AiProfile, system: String, user: String, deep: Boolean): AiAnswer = withContext(Dispatchers.IO) {
        val base = profile.baseUrl.trim().trimEnd('/')
        if (base.isEmpty()) throw UserError(UiText.res(R.string.ai_no_address), "no base url")
        if (profile.apiKey.isBlank()) throw UserError(UiText.res(R.string.ai_no_key), "no key")
        val ways = AiRoutes.order(AiRoutes.plan(profile.route, vpnCount()), lastGood[profile.id], failedAt, System.currentTimeMillis())
        if (ways.isEmpty()) throw UserError(UiText.res(R.string.ai_no_vpn), "no VPN profiles")
        val models = AiRoutes.models(profile, deep)
        if (models.isEmpty()) throw UserError(UiText.res(R.string.ai_no_model_name), "no model")
        var last: Exception? = null
        var busy = false
        ways@ for (way in ways) {
            // every model of the last way was busy: the service is overloaded, another way out will not help —
            // better let the next service answer (AiFallback) than wait through all the VPN profiles
            if (busy) break
            val http = try { client(way) } catch (e: IOException) { last = e; continue }
            val where = if (way == AiRoutes.DIRECT) "напрямую" else "через VPN ${way + 1}"
            busy = false
            for ((n, model) in models.withIndex()) {
                try {
                    val answer = try {
                        once(http, profile, base, model, system, user, deep)
                    } catch (e: Refused) {
                        // a free router picks some model each time: an empty answer is worth one more try
                        if (e.why == "empty") once(http, profile, base, model, system, user, deep) else throw e
                    }
                    lastGood[profile.id] = way
                    failedAt.remove(way)
                    return@withContext answer
                } catch (e: Refused) {
                    DebugLog.w("AI", "${profile.name} · $model · $where: HTTP ${e.code}: ${e.why}")
                    last = e.error
                    when {
                        AiRoutes.nextModel(e.code) -> { if (n == models.lastIndex) busy = true; continue }
                        AiRoutes.nextRoute(e.code) -> continue@ways
                        else -> throw e.error
                    }
                } catch (e: IOException) {
                    // the network or this way out failed: the next way may work
                    DebugLog.w("AI", "${profile.name} · $model · $where: ${e.message}")
                    last = e
                    failedAt[way] = System.currentTimeMillis()
                    continue@ways
                }
            }
        }
        throw last ?: IOException("no answer")
    }

    private class Refused(val code: Int, val why: String, val error: UserError) : Exception(why)

    private fun once(http: OkHttpClient, profile: AiProfile, base: String, model: String, system: String, user: String, deep: Boolean): AiAnswer {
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
                    401 -> R.string.ai_bad_key
                    403, 451 -> R.string.ai_refused
                    402 -> R.string.ai_no_credits
                    404 -> R.string.ai_no_model
                    429 -> R.string.ai_limit
                    else -> R.string.ai_http
                }
                throw Refused(r.code, why, UserError(UiText.res(res, r.code, "$model: $why"), "HTTP ${r.code}: $why"))
            }
            val answer = if (claude) AiWire.parseAnthropic(text) else AiWire.parseOpenAi(text)
            if (answer.text.isBlank()) throw Refused(503, "empty", UserError(UiText.res(R.string.ai_empty), "empty answer"))
            return answer
        }
    }

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
