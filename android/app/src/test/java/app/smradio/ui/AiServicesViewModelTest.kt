package app.smradio.ui

import app.smradio.ai.AiAnswer
import app.smradio.ai.AiAsk
import app.smradio.ai.AiConfig
import app.smradio.ai.AiConfigStore
import app.smradio.ai.AiKinds
import app.smradio.ai.AiProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** The hidden list of AI services: add with sensible defaults, order of tries, check. */
@OptIn(ExperimentalCoroutinesApi::class)
class AiServicesViewModelTest {
    private class MemoryStore : AiConfigStore {
        override val config = MutableStateFlow(AiConfig())
        override fun save(config: AiConfig) { this.config.value = config }
    }

    private class FakeAsk : AiAsk {
        var fail = false
        override suspend fun ask(profile: AiProfile, system: String, user: String, deep: Boolean): AiAnswer {
            if (fail) throw java.io.IOException("401")
            return AiAnswer("OK")
        }
    }

    private val dispatcher = UnconfinedTestDispatcher()
    private val store = MemoryStore()
    private val ask = FakeAsk()
    private var n = 0
    private lateinit var vm: AiServicesViewModel

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        vm = AiServicesViewModel(store, ask, io = dispatcher, clock = { 0L }, newId = { "id${n++}" })
    }

    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `a service without its address and models takes the defaults of its kind`() {
        assertNull(vm.add(AiKinds.OPENROUTER, "", " sk-or-1 ", "", "", ""))
        val p = store.config.value.profiles.single()
        assertEquals("OpenRouter", p.name)
        assertEquals("https://openrouter.ai/api/v1", p.baseUrl)
        assertEquals("sk-or-1", p.apiKey)
        assertEquals("openrouter/free", p.model)
    }

    @Test fun `no key or no address for a generic server is refused`() {
        assertNotNull(vm.add(AiKinds.ZAI, "", "", "", "", ""))
        assertNotNull(vm.add(AiKinds.OPENAI, "", "key", "m", "", ""))
        assertEquals(0, store.config.value.profiles.size)
    }

    @Test fun `services move in the order of tries`() {
        vm.add(AiKinds.OPENROUTER, "", "k", "", "", "")
        vm.add(AiKinds.ZAI, "", "k", "", "", "")
        vm.add(AiKinds.OPENROUTER, "", "k2", "", "", "")
        assertEquals(listOf("OpenRouter", "Z.ai", "OpenRouter 2"), store.config.value.profiles.map { it.name })
        vm.move("id1", -1)
        assertEquals(listOf("Z.ai", "OpenRouter", "OpenRouter 2"), store.config.value.profiles.map { it.name })
        vm.move("id1", -1)
        assertEquals("Z.ai", store.config.value.profiles.first().name)
    }

    @Test fun `the check says whether the service answered`() {
        vm.add(AiKinds.ZAI, "", "k", "", "", "")
        vm.test("id0")
        assertEquals(true, vm.tests.value["id0"] is app.smradio.text.UiText.Res)
        ask.fail = true
        vm.test("id0")
        assertEquals(true, vm.tests.value["id0"] is app.smradio.text.UiText.Join)
    }

    @Test fun `one route for all services, and new services take it too`() {
        vm.add(AiKinds.OPENROUTER, "", "k", "", "", "")
        vm.add(AiKinds.ZAI, "", "k", "", "", "")
        vm.setRouteAll(app.smradio.ai.AiRoutes.VPN)
        assertEquals(listOf("vpn", "vpn"), store.config.value.profiles.map { it.route })
        vm.add(AiKinds.CLAUDE, "", "k", "", "", "")
        assertEquals("vpn", store.config.value.profiles.last().route)
        vm.cycleRoute("id0")
        assertEquals("direct", store.config.value.profiles.first().route)
    }
}
