package app.smradio.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Request bodies and answers of OpenRouter, Z.ai, Claude and OpenAI-compatible servers. */
class AiWireTest {
    private fun obj(s: String) = Json.parseToJsonElement(s).jsonObject

    @Test fun `a plain question has the model, the two messages and no search`() {
        val b = obj(AiWire.openAiBody(AiKinds.OPENAI, "m1", "sys", "hi", search = true))
        assertEquals("m1", b["model"]!!.jsonPrimitive.content)
        assertEquals(listOf("system", "user"), b["messages"]!!.jsonArray.map { it.jsonObject["role"]!!.jsonPrimitive.content })
        assertFalse("plugins" in b || "tools" in b)
    }

    @Test fun `OpenRouter searches with the web plugin, Z_ai with its web_search tool`() {
        val or = obj(AiWire.openAiBody(AiKinds.OPENROUTER, "m", "s", "u", search = true))
        assertEquals("web", or["plugins"]!!.jsonArray[0].jsonObject["id"]!!.jsonPrimitive.content)
        val z = obj(AiWire.openAiBody(AiKinds.ZAI, "m", "s", "u", search = true))
        val tool = z["tools"]!!.jsonArray[0].jsonObject
        assertEquals("web_search", tool["type"]!!.jsonPrimitive.content)
        assertEquals("true", (tool["web_search"] as JsonObject)["search_result"]!!.jsonPrimitive.content)
        assertFalse("plugins" in obj(AiWire.openAiBody(AiKinds.OPENROUTER, "m", "s", "u", search = false)))
        val g = obj(AiWire.openAiBody(AiKinds.GEMINI, "m", "s", "u", search = true))
        assertFalse("Gemini refuses fields it does not know", "plugins" in g || "tools" in g)
    }

    @Test fun `Claude gets the system apart and the web search server tool`() {
        val b = obj(AiWire.anthropicBody("c", "sys", "u", search = true))
        assertEquals("sys", b["system"]!!.jsonPrimitive.content)
        assertEquals("web_search", b["tools"]!!.jsonArray[0].jsonObject["name"]!!.jsonPrimitive.content)
        assertTrue("max_tokens" in b)
    }

    @Test fun `an OpenRouter answer gives the text and its cited links once each`() {
        val a = AiWire.parseOpenAi(
            """{"choices":[{"message":{"role":"assistant","content":"About rain.",
              "annotations":[{"type":"url_citation","url_citation":{"url":"https://a.com/x","title":"A"}},
                             {"type":"url_citation","url_citation":{"url":"https://a.com/x/","title":"A again"}}]}}]}""",
        )
        assertEquals("About rain.", a.text)
        assertEquals(listOf(AiSource("A", "https://a.com/x")), a.sources)
    }

    @Test fun `a Z_ai answer takes the sources from its search results and drops the thinking`() {
        val a = AiWire.parseOpenAi(
            """{"choices":[{"message":{"content":"<think>hmm</think>Text"}}],"web_search":[{"title":"Wiki","link":"https://w.org/s"}]}""",
        )
        assertEquals("Text", a.text)
        assertEquals(listOf(AiSource("Wiki", "https://w.org/s")), a.sources)
    }

    @Test fun `a Claude answer joins the text blocks and collects the search results`() {
        val a = AiWire.parseAnthropic(
            """{"content":[
              {"type":"server_tool_use","name":"web_search"},
              {"type":"web_search_tool_result","content":[{"type":"web_search_result","url":"https://r.com","title":"R"}]},
              {"type":"text","text":"Part one. ","citations":[{"type":"web_search_result_location","url":"https://c.com","title":"C"}]},
              {"type":"text","text":"Part two."}]}""",
        )
        assertEquals("Part one. Part two.", a.text)
        assertEquals(listOf("https://r.com", "https://c.com"), a.sources.map { it.url })
    }

    @Test fun `the error message of a service is read from both shapes`() {
        assertEquals("No credits", AiWire.error("""{"error":{"message":"No credits","code":402}}"""))
        assertEquals("bad", AiWire.error("""{"error":"bad"}"""))
        assertNull(AiWire.error("<html>"))
    }

    private fun refused(parse: () -> AiAnswer): String? = try {
        parse()
        null
    } catch (e: IllegalArgumentException) {
        e.message
    }

    @Test fun `an answer without a message says why, or that there is no answer`() {
        assertEquals("Rate limited", refused { AiWire.parseOpenAi("""{"error":{"message":"Rate limited"}}""") })
        assertEquals("no answer", refused { AiWire.parseOpenAi("""{"choices":[]}""") })
        assertEquals("not JSON", refused { AiWire.parseOpenAi("[1]") })
        assertEquals("Overloaded", refused { AiWire.parseAnthropic("""{"error":"Overloaded"}""") })
        assertEquals("no answer", refused { AiWire.parseAnthropic("""{"id":"x"}""") })
        assertEquals("not JSON", refused { AiWire.parseAnthropic("\"text\"") })
    }

    @Test fun `content sent as parts is joined, missing content is empty`() {
        val parts = AiWire.parseOpenAi("""{"choices":[{"message":{"content":[{"type":"text","text":"One "},{"type":"image"},5,{"text":"two"}]}}]}""")
        assertEquals("One two", parts.text)
        assertEquals("", AiWire.parseOpenAi("""{"choices":[{"message":{"content":{"x":1}}}]}""").text)
        assertEquals("", AiWire.parseOpenAi("""{"choices":[{"message":{"content":null}}]}""").text)
    }

    @Test fun `citations without a link and odd entries are skipped`() {
        val open = AiWire.parseOpenAi(
            """{"choices":[{"message":{"content":"x","annotations":[1,{"type":"url_citation"},{"url":"https://flat.com"}]}}],
               "web_search":[2,{"title":"no link"},{"link":"https://z.com"}]}""",
        )
        assertEquals(listOf(AiSource("", "https://flat.com"), AiSource("", "https://z.com")), open.sources)
        val claude = AiWire.parseAnthropic(
            """{"content":[3,{"type":"text"},{"type":"text","text":"y","citations":[4,{"title":"none"}]},
               {"type":"web_search_tool_result","content":{"error":"too many"}},
               {"type":"web_search_tool_result","content":[5,{"title":"no url"}]}]}""",
        )
        assertEquals("y", claude.text)
        assertTrue(claude.sources.isEmpty())
    }

    @Test fun `Claude without the search gets no tools`() =
        assertFalse("tools" in obj(AiWire.anthropicBody("m", "s", "u", search = false)))

    @Test fun `an error without a message is shown whole, an empty one is no error`() {
        assertEquals("""{"code":500}""", AiWire.error("""{"error":{"code":500}}"""))
        assertNull(AiWire.error("""{"error":null}"""))
        assertNull(AiWire.error("""{"error":[1]}"""))
        assertNull(AiWire.error("[1]"))
    }
}
