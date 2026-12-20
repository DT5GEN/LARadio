package app.smradio.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.smradio.AppContainer
import app.smradio.R
import app.smradio.ai.AiAsk
import app.smradio.ai.AiConfig
import app.smradio.ai.AiConfigStore
import app.smradio.ai.AiKinds
import app.smradio.ai.AiProfile
import app.smradio.data.userText
import app.smradio.debug.DebugLog
import app.smradio.text.UiText
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The "AI services" screen: services in the order they are tried, add, check, move, remove. */
class AiServicesViewModel(
    private val store: AiConfigStore,
    private val ai: AiAsk,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { java.util.UUID.randomUUID().toString() },
) : ViewModel() {
    val config: StateFlow<AiConfig> = store.config

    private val _tests = MutableStateFlow<Map<String, UiText>>(emptyMap())
    /** check verdict per profile id */
    val tests: StateFlow<Map<String, UiText>> = _tests.asStateFlow()

    /** Null when added, otherwise why not. Empty address or models take the defaults of the kind. */
    fun add(kind: String, name: String, key: String, model: String, deepModel: String, baseUrl: String): UiText? {
        if (key.isBlank()) return UiText.res(R.string.ai_no_key)
        val k = AiKinds.of(kind)
        val base = baseUrl.trim().ifBlank { k.baseUrl }
        if (base.isBlank()) return UiText.res(R.string.ai_no_address)
        val m = model.trim().ifBlank { k.model }
        if (m.isBlank()) return UiText.res(R.string.ai_no_model_name)
        val list = store.config.value.profiles
        val title = name.trim().ifBlank {
            val same = list.count { it.kind == k.id }
            if (same == 0) k.label else "${k.label} ${same + 1}"
        }
        val c = store.config.value
        store.save(c.copy(profiles = list + AiProfile(newId(), title, k.id, base, key.trim(), m, deepModel.trim().ifBlank { k.deepModel.takeIf { it != m }.orEmpty() }, c.route)))
        DebugLog.i("AI", "добавлен сервис $title (${k.id}, $m)")
        return null
    }

    fun remove(id: String) {
        store.save(store.config.value.let { c -> c.copy(profiles = c.profiles.filter { it.id != id }) })
        _tests.update { it - id }
    }

    /** The same route for every service (and for the ones added later). */
    fun setRouteAll(route: String) {
        store.save(store.config.value.let { c -> AiConfig(c.profiles.map { it.copy(route = route) }, route) })
        _tests.value = emptyMap()
    }

    /** Open an answer by itself when it is ready, or by a tap on its glowing button. */
    fun setAutoOpen(on: Boolean) = store.save(store.config.value.copy(autoOpen = on))

    /** Auto → only VPN → direct → auto. */
    fun cycleRoute(id: String) {
        store.save(store.config.value.let { c -> c.copy(profiles = c.profiles.map { if (it.id == id) it.copy(route = app.smradio.ai.AiRoutes.cycle(it.route)) else it }) })
        _tests.update { it - id }
    }

    /** Up (-1) or down (+1) in the order of tries. */
    fun move(id: String, delta: Int) {
        val list = store.config.value.profiles.toMutableList()
        val i = list.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in list.indices) return
        list.add(j, list.removeAt(i))
        store.save(store.config.value.copy(profiles = list))
    }

    /** A tiny question to the service: is the key right, is the model there, how long it takes. */
    fun test(id: String) {
        val p = store.config.value.profiles.firstOrNull { it.id == id } ?: return
        _tests.update { it + (id to UiText.res(R.string.ai_testing)) }
        viewModelScope.launch {
            val started = clock()
            val verdict = try {
                withContext(io) { ai.ask(p, "Reply with the single word OK.", "Ping", deep = false) }
                UiText.res(R.string.ai_test_ok, String.format(java.util.Locale.US, "%.1f", (clock() - started) / 1000.0), p.model)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                UiText.Join(listOf(UiText.Raw("✗"), e.userText(UiText.res(R.string.error_generic))))
            }
            DebugLog.i("AI", "проверка ${p.name}: ${if (verdict is UiText.Join) "ошибка" else "ок"}")
            _tests.update { it + (id to verdict) }
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { AiServicesViewModel(container.songs.aiConfig, container.songs.aiAsk) }
        }
    }
}
