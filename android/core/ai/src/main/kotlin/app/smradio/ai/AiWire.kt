package app.smradio.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** A link the answer is based on. */
@kotlinx.serialization.Serializable
data class AiSource(val title: String, val url: String)

/** What a service answered: the text and, after a web search, its sources. */
data class AiAnswer(val text: String, val sources: List<AiSource> = emptyList())

/**
 * Request bodies and answers of the two APIs (plain JSON, no network: unit-tested). Web search: OpenRouter's "web"
 * plugin (citations come back as `url_citation` annotations), Z.ai's `web_search` tool (results in a top-level
 * `web_search` array), Claude's `web_search` server tool (citations on the text blocks); a plain OpenAI-compatible
 * server gets no search.
 */
object AiWire {
    private val json = Json { ignoreUnknownKeys = true }
    const val MAX_TOKENS = 3000

    fun openAiBody(kind: String, model: String, system: String, user: String, search: Boolean): String = buildJsonObject {
        put("model", model)
        putJsonArray("messages") {
            addJsonObject { put("role", "system"); put("content", system) }
            addJsonObject { put("role", "user"); put("content", user) }
        }
        put("max_tokens", MAX_TOKENS)
        if (search && kind == AiKinds.OPENROUTER) {
            putJsonArray("plugins") { addJsonObject { put("id", "web"); put("max_results", 6) } }
        }
        if (search && kind == AiKinds.ZAI) {
            putJsonArray("tools") {
                addJsonObject {
                    put("type", "web_search")
                    putJsonObject("web_search") { put("enable", true); put("search_result", true); put("count", 8) }
                }
            }
        }
    }.toString()

    fun anthropicBody(model: String, system: String, user: String, search: Boolean): String = buildJsonObject {
        put("model", model)
        put("max_tokens", MAX_TOKENS)
        put("system", system)
        putJsonArray("messages") { addJsonObject { put("role", "user"); put("content", user) } }
        if (search) {
            putJsonArray("tools") {
                addJsonObject { put("type", "web_search_20250305"); put("name", "web_search"); put("max_uses", 5) }
            }
        }
    }.toString()

    /** The error message a service put in its answer, if any (`{"error":{"message":…}}` or `{"error":"…"}`). */
    fun error(body: String): String? = try {
        when (val e = json.parseToJsonElement(body).obj()?.get("error")) {
            is JsonObject -> e.str("message") ?: e.toString()
            is JsonPrimitive -> e.contentOrNull
            else -> null
        }
    } catch (_: Exception) {
        null
    }

    fun parseOpenAi(body: String): AiAnswer {
        val root = json.parseToJsonElement(body).obj() ?: throw IllegalArgumentException("not JSON")
        val message = root.arr("choices")?.firstOrNull()?.obj()?.get("message")?.obj()
            ?: throw IllegalArgumentException(error(body) ?: "no answer")
        val text = when (val c = message["content"]) {
            is JsonPrimitive -> c.contentOrNull.orEmpty()
            // some servers send the content as parts
            is JsonArray -> c.mapNotNull { it.obj()?.str("text") }.joinToString("")
            else -> ""
        }
        val sources = ArrayList<AiSource>()
        message.arr("annotations")?.forEach { a ->
            val o = a.obj() ?: return@forEach
            val c = o["url_citation"]?.obj() ?: o
            c.str("url")?.let { sources += AiSource(c.str("title").orEmpty(), it) }
        }
        root.arr("web_search")?.forEach { r ->
            val o = r.obj() ?: return@forEach
            o.str("link")?.let { sources += AiSource(o.str("title").orEmpty(), it) }
        }
        return AiAnswer(clean(text), dedupe(sources))
    }

    fun parseAnthropic(body: String): AiAnswer {
        val root = json.parseToJsonElement(body).obj() ?: throw IllegalArgumentException("not JSON")
        val blocks = root.arr("content") ?: throw IllegalArgumentException(error(body) ?: "no answer")
        val text = StringBuilder()
        val sources = ArrayList<AiSource>()
        for (b in blocks) {
            val o = b.obj() ?: continue
            when (o.str("type")) {
                "text" -> {
                    text.append(o.str("text").orEmpty())
                    o.arr("citations")?.forEach { c -> c.obj()?.let { x -> x.str("url")?.let { sources += AiSource(x.str("title").orEmpty(), it) } } }
                }
                "web_search_tool_result" -> (o["content"] as? JsonArray)?.forEach { r ->
                    r.obj()?.let { x -> x.str("url")?.let { sources += AiSource(x.str("title").orEmpty(), it) } }
                }
            }
        }
        return AiAnswer(clean(text.toString()), dedupe(sources))
    }

    /** Some models think aloud in `<think>…</think>` before the answer. */
    private fun clean(text: String) = text.replace(Regex("(?s)<think>.*?</think>"), "").trim()

    private fun dedupe(list: List<AiSource>) = list.distinctBy { it.url.trimEnd('/') }

    private fun JsonElement.obj(): JsonObject? = this as? JsonObject
    private fun JsonObject.arr(k: String): JsonArray? = this[k] as? JsonArray
    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
}
