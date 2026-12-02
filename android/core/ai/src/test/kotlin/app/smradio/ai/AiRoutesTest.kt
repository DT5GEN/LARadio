package app.smradio.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which way a request goes (direct, through the VPN profiles) and which models are tried. */
class AiRoutesTest {
    private fun p(kind: String, model: String, route: String = AiRoutes.AUTO, deep: String = "") =
        AiProfile("1", "x", kind, "https://x", "k", model, deep, route)

    @Test fun `auto goes direct first, then through each VPN profile`() =
        assertEquals(listOf(AiRoutes.DIRECT, 0, 1), AiRoutes.plan(AiRoutes.AUTO, vpnCount = 2))

    @Test fun `vpn only never goes direct, direct never through a VPN`() {
        assertEquals(listOf(0, 1), AiRoutes.plan(AiRoutes.VPN, vpnCount = 2))
        assertEquals(emptyList<Int>(), AiRoutes.plan(AiRoutes.VPN, vpnCount = 0))
        assertEquals(listOf(AiRoutes.DIRECT), AiRoutes.plan(AiRoutes.DIRECT_ONLY, vpnCount = 3))
    }

    @Test fun `a busy free Z_ai model falls back to the other free one`() {
        assertEquals(listOf("glm-4.7-flash", "glm-4.5-flash"), AiRoutes.models(p(AiKinds.ZAI, "glm-4.7-flash"), deep = false))
        assertEquals(listOf("a", "b"), AiRoutes.models(p(AiKinds.OPENAI, " a, b ,"), deep = false))
        assertEquals(listOf("big", "glm-4.5-flash"), AiRoutes.models(p(AiKinds.ZAI, "glm-4.7-flash", deep = "big"), deep = true))
    }

    @Test fun `overload or a missing model tries the next model, a refusal by the network tries the next way`() {
        assertTrue(AiRoutes.nextModel(429))
        assertTrue(AiRoutes.nextModel(404))
        assertTrue(AiRoutes.nextModel(503))
        assertFalse(AiRoutes.nextModel(401))
        assertTrue(AiRoutes.nextRoute(403))
        assertTrue(AiRoutes.nextRoute(451))
        assertFalse(AiRoutes.nextRoute(402))
    }

    @Test fun `the route chip goes auto, vpn, direct and round`() {
        assertEquals(AiRoutes.VPN, AiRoutes.cycle(AiRoutes.AUTO))
        assertEquals(AiRoutes.DIRECT_ONLY, AiRoutes.cycle(AiRoutes.VPN))
        assertEquals(AiRoutes.AUTO, AiRoutes.cycle(AiRoutes.DIRECT_ONLY))
    }

    @Test fun `the way that answered last goes first, ways that failed lately go last`() {
        val ways = listOf(AiRoutes.DIRECT, 0, 1, 2, 3, 4)
        assertEquals(listOf(4, AiRoutes.DIRECT, 2, 3, 0, 1), AiRoutes.order(ways, lastGood = 4, failedAt = mapOf(0 to 900L, 1 to 950L), now = 1000L))
        // ten minutes later the failed ones are tried in their places again
        assertEquals(ways, AiRoutes.order(ways, lastGood = null, failedAt = mapOf(0 to 0L), now = AiRoutes.COOL_MS + 1))
    }
}
