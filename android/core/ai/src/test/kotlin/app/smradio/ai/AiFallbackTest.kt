package app.smradio.ai

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Services tried one after another: if one does not answer, the next one does. */
class AiFallbackTest {
    private fun p(id: String) = AiProfile(id, id, AiKinds.OPENAI, "https://x", "k", "m")
    private var now = 0L
    private val fallback = AiFallback { now }
    private val a = p("a")
    private val b = p("b")
    private val c = p("c")

    @Test fun `the first service that answers wins`() = runBlocking {
        val tried = mutableListOf<String>()
        val (who, v) = fallback.first(listOf(a, b, c)) { tried += it.id; if (it.id == "a") throw java.io.IOException("down") else "ok ${it.id}" }
        assertEquals("b", who.id)
        assertEquals("ok b", v)
        assertEquals(listOf("a", "b"), tried)
    }

    @Test fun `the one that answered goes first next time, a failed one goes last for ten minutes`() = runBlocking {
        fallback.first(listOf(a, b, c)) { if (it.id == "a") throw java.io.IOException("down") else "ok" }
        assertEquals(listOf("b", "c", "a"), fallback.order(listOf(a, b, c)).map { it.id })
        now += AiFallback.COOL_MS
        assertEquals(listOf("b", "a", "c"), fallback.order(listOf(a, b, c)).map { it.id })
    }

    @Test fun `when all fail the error names each service`() = runBlocking {
        try {
            fallback.first(listOf(a, b)) { throw java.io.IOException("no ${it.id}") }
            fail()
        } catch (e: AiFallback.AllFailed) {
            assertEquals(listOf("a", "b"), e.errors.map { it.first.id })
            assertTrue(e.message!!.contains("no b"))
        }
    }

    @Test fun `with no services connected the error says so`() = runBlocking {
        try {
            fallback.first(emptyList()) { "never" }
            fail()
        } catch (e: AiFallback.AllFailed) {
            assertTrue(e.errors.isEmpty())
            assertEquals("no AI services", e.message)
        }
    }
}
