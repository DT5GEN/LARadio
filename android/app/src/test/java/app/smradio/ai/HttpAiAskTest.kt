package app.smradio.ai

import app.smradio.R
import app.smradio.data.UserError
import app.smradio.text.UiText
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

/**
 * The HTTP client of the AI services with the network replaced by a script: which address, headers and model each
 * request carries, and where it turns when a model is busy, a key is wrong or a way out does not work.
 */
class HttpAiAskTest {
    /** one request as the service got it */
    private class Sent(val way: Int, val request: Request, val model: String)

    private val sent = mutableListOf<Sent>()
    /** the answer to a request: status and body, or a network error */
    private var reply: (Sent) -> Pair<Int, String> = { 200 to ok("Hi") }
    private val brokenWays = mutableSetOf<Int>()
    private var ways = 0

    private fun client(way: Int): OkHttpClient {
        if (way in brokenWays) throw IOException("way $way cannot start")
        return OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val body = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
            val s = Sent(way, request, Regex("\"model\":\"([^\"]*)\"").find(body)!!.groupValues[1])
            sent += s
            val (code, text) = reply(s)
            if (code < 0) throw IOException("network down")
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("HTTP $code")
                .body(text.toResponseBody("application/json".toMediaType())).build()
        }.build()
    }

    private val ai = HttpAiAsk(::client) { ways }

    private fun ok(text: String) = """{"choices":[{"message":{"content":"$text"}}]}"""
    private fun error(message: String) = """{"error":{"message":"$message"}}"""

    private val openAi = AiProfile("o", "Server", AiKinds.OPENAI, "https://ai.example.org/v1/", " key ", "m1, m2")
    private val zai = AiProfile("z", "Z.ai", AiKinds.ZAI, "https://api.z.ai/api/paas/v4", "key", "glm-4.7-flash")
    private val claude = AiProfile("c", "Claude", AiKinds.CLAUDE, "https://api.anthropic.com/v1", "key", "haiku", deepModel = "sonnet")
    private val router = AiProfile("r", "OpenRouter", AiKinds.OPENROUTER, "https://openrouter.ai/api/v1", "key", "free")

    private fun ask(p: AiProfile, deep: Boolean = false) = runBlocking { ai.ask(p, "system", "user", deep) }

    /** the screen text of the error the request ends with */
    private fun refusal(p: AiProfile): Int = try {
        ask(p)
        fail("an error was expected")
        0
    } catch (e: UserError) {
        (e.text as UiText.Res).id
    }

    @Test fun `an OpenAI-compatible server is asked at its chat address with the key as a bearer`() {
        assertEquals("Hi", ask(openAi).text)
        val r = sent.single().request
        assertEquals("https://ai.example.org/v1/chat/completions", r.url.toString())
        assertEquals("Bearer key", r.header("Authorization"))
        assertEquals("m1", sent.single().model)
    }

    @Test fun `Claude is asked at its messages address with its own key header`() {
        reply = { 200 to """{"content":[{"type":"text","text":"Hello"}]}""" }
        assertEquals("Hello", ask(claude).text)
        val r = sent.single().request
        assertEquals("https://api.anthropic.com/v1/messages", r.url.toString())
        assertEquals("key", r.header("x-api-key"))
        assertTrue(r.header("anthropic-version") != null)
        assertEquals(null, r.header("Authorization"))
    }

    @Test fun `the detailed analysis asks the deep model`() {
        reply = { 200 to """{"content":[{"type":"text","text":"Long"}]}""" }
        ask(claude, deep = true)
        assertEquals("sonnet", sent.single().model)
    }

    @Test fun `OpenRouter is told which app asks`() {
        ask(router)
        assertEquals("Santa Monica Radio", sent.single().request.header("X-Title"))
        assertTrue(sent.single().request.header("HTTP-Referer").orEmpty().startsWith("https://"))
    }

    @Test fun `a busy model gives way to the next one and then to the spare model of the service`() {
        reply = { if (it.model == "glm-4.5-flash") 200 to ok("spare") else 429 to error("busy") }
        assertEquals("spare", ask(zai).text)
        assertEquals(listOf("glm-4.7-flash", "glm-4.5-flash"), sent.map { it.model })
    }

    @Test fun `an empty answer is asked once more before the next model`() {
        var n = 0
        reply = { if (n++ == 0) 200 to ok("") else 200 to ok("second") }
        assertEquals("second", ask(openAi).text)
        assertEquals(listOf("m1", "m1"), sent.map { it.model })
    }

    @Test fun `when every model is busy the next service answers instead of the other ways out`() {
        ways = 2
        reply = { 429 to error("Rate limited") }
        assertEquals(R.string.ai_limit, refusal(openAi))
        assertEquals(listOf(-1, -1), sent.map { it.way })
    }

    @Test fun `a service that refuses this country is asked through the next way out, which goes first next time`() {
        ways = 2
        reply = { if (it.way == AiRoutes.DIRECT) 403 to error("Access denied") else 200 to ok("from way ${it.way}") }
        assertEquals("from way 0", ask(openAi).text)
        assertEquals(listOf(-1, 0), sent.map { it.way })
        sent.clear()
        ask(openAi)
        assertEquals(listOf(0), sent.map { it.way })
    }

    @Test fun `a refusal on every way out ends with the refusal`() {
        ways = 1
        reply = { 451 to error("Unavailable") }
        assertEquals(R.string.ai_refused, refusal(openAi))
        assertEquals(listOf(-1, 0), sent.map { it.way })
    }

    @Test fun `a wrong key or no money ends at once, no other model or way is tried`() {
        ways = 2
        reply = { 401 to error("bad key") }
        assertEquals(R.string.ai_bad_key, refusal(openAi))
        assertEquals(1, sent.size)
        sent.clear()
        reply = { 402 to "no json at all" }
        assertEquals(R.string.ai_no_credits, refusal(openAi))
        assertEquals(1, sent.size)
    }

    @Test fun `the log line keeps the status and the reason of the service`() {
        reply = { 401 to error("Invalid API key") }
        try {
            ask(openAi)
            fail("an error was expected")
        } catch (e: UserError) {
            assertEquals("HTTP 401: Invalid API key", e.message)
        }
    }

    @Test fun `a retired model and a server error move on to the next model`() {
        reply = { if (it.model == "m1") 404 to error("no such model") else 500 to "oops" }
        assertEquals(R.string.ai_http, refusal(openAi))
        assertEquals(listOf("m1", "m2"), sent.map { it.model })
    }

    @Test fun `a model that is gone everywhere says so`() {
        reply = { 404 to error("no such model") }
        assertEquals(R.string.ai_no_model, refusal(openAi))
    }

    @Test fun `an empty answer twice from every model is an empty answer`() {
        reply = { 200 to ok("") }
        assertEquals(R.string.ai_empty, refusal(openAi))
        assertEquals(4, sent.size)
    }

    @Test fun `a broken network goes to the next way out`() {
        ways = 1
        reply = { if (it.way == AiRoutes.DIRECT) -1 to "" else 200 to ok("ok") }
        assertEquals("ok", ask(openAi).text)
        assertEquals(listOf(-1, 0), sent.map { it.way })
    }

    @Test fun `a way out that cannot start is skipped`() {
        ways = 1
        brokenWays += AiRoutes.DIRECT
        assertEquals("Hi", ask(openAi).text)
        assertEquals(listOf(0), sent.map { it.way })
    }

    @Test fun `when no way out works the network error is told`() {
        reply = { -1 to "" }
        try {
            ask(openAi)
            fail("an error was expected")
        } catch (e: IOException) {
            assertEquals("network down", e.message)
        }
    }

    @Test fun `with no way out at all the error says there is no answer`() {
        brokenWays += AiRoutes.DIRECT
        try {
            ask(openAi)
            fail("an error was expected")
        } catch (e: IOException) {
            assertEquals("way -1 cannot start", e.message)
        }
    }

    @Test fun `a service without address, key, way or model is not asked`() {
        assertEquals(R.string.ai_no_address, refusal(openAi.copy(baseUrl = " / ")))
        assertEquals(R.string.ai_no_key, refusal(openAi.copy(apiKey = " ")))
        assertEquals(R.string.ai_no_vpn, refusal(openAi.copy(route = AiRoutes.VPN)))
        assertEquals(R.string.ai_no_model_name, refusal(openAi.copy(model = " , ")))
        assertTrue(sent.isEmpty())
    }
}
