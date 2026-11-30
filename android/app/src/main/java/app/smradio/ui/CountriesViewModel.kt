package app.smradio.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.smradio.AppContainer
import app.smradio.data.CatalogCountryStations
import app.smradio.data.CountrySelection
import app.smradio.data.CountryStations
import app.smradio.debug.DebugLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** State of "update the stations of this country". */
data class CountrySyncState(val busy: Boolean = false, val error: String? = null)

/** "Countries" screen: up to three country tabs, their stations from Radio Browser, stations added by hand. */
class CountriesViewModel(
    private val stations: CountryStations,
    private val selection: CountrySelection,
    private val readFile: suspend (Uri) -> String?,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    val syncInfo: StateFlow<Map<String, Pair<Long, Int>>> = stations.syncInfo
    private val _syncState = MutableStateFlow<Map<String, CountrySyncState>>(emptyMap())
    val syncState: StateFlow<Map<String, CountrySyncState>> = _syncState.asStateFlow()

    /** text, isError */
    private val _userMsg = MutableStateFlow<Pair<String, Boolean>?>(null)
    val userMsg: StateFlow<Pair<String, Boolean>?> = _userMsg.asStateFlow()
    private val _userBusy = MutableStateFlow(false)
    val userBusy: StateFlow<Boolean> = _userBusy.asStateFlow()

    private var selected: List<String> = emptyList()

    init {
        viewModelScope.launch { selection.selectedRegions.collect { selected = it } }
        viewModelScope.launch { autoSync() }
    }

    fun clearUserMsg() { _userMsg.value = null }

    fun syncCountry(id: String) { viewModelScope.launch { doSync(id) } }

    fun syncAllCountries() { viewModelScope.launch { selected.forEach { doSync(it) } } }

    /** Tick / untick a country (at most 3, at least 1). A newly ticked country is downloaded right away. */
    fun toggleCountry(id: String) {
        val cur = selected
        val next = when {
            id in cur -> if (cur.size > 1) cur - id else return
            cur.size >= 3 -> return
            else -> cur + id
        }
        selected = next
        DebugLog.i("UI", "страны: ${cur.joinToString()} → ${next.joinToString()}")
        viewModelScope.launch {
            selection.saveSelectedRegions(next)
            if (id !in cur) {
                selection.saveRegion(id)
                doSync(id)
            }
        }
    }

    /** Manual form: checks that the stream really plays, then saves the station. */
    fun addManualStation(code: String, name: String, address: String, genre: String, freq: String) {
        busy("Проверяю доступ к станции…", "станция не добавлена", "Не добавлено") {
            if (name.isBlank()) throw java.io.IOException("введите название")
            val n = stations.addManual(code, name.trim(), address, genre, freq)
            if (n == 0) "Такая станция уже есть." to true else ("Станция «${name.trim()}» добавлена." + ensureSelected(code)) to false
        }
    }

    /** File import (Radio Browser json / m3u / pls / xspf) into the chosen country. */
    fun importStationsFile(code: String, uri: Uri) {
        busy("Читаю файл…", "импорт не удался", "Импорт не удался") {
            val text = readFile(uri) ?: throw java.io.IOException("не удалось открыть файл")
            val n = stations.importText(code, text)
            val head = if (n == 0) "Все станции из файла уже были добавлены." else "Импортировано станций: $n. Рабочий ли поток, проверяется при запуске."
            (head + ensureSelected(code)) to false
        }
    }

    private fun busy(progress: String, logText: String, errorText: String, work: suspend () -> Pair<String, Boolean>) {
        if (_userBusy.value) return
        viewModelScope.launch {
            _userBusy.value = true
            _userMsg.value = progress to false
            try {
                _userMsg.value = work()
            } catch (e: Exception) {
                DebugLog.e("User", "$logText: ${e.message}")
                _userMsg.value = "$errorText: ${e.message ?: "ошибка"}" to true
            } finally {
                _userBusy.value = false
            }
        }
    }

    /** Once a day (at app start) refresh the stations of the chosen countries. */
    private suspend fun autoSync() {
        val now = clock()
        for (id in selection.selectedRegions.first().filter { it != "la" }) {
            val at = stations.syncInfo.value[id]?.first
            if (at == null || now - at > 24 * 3_600_000L) doSync(id)
        }
    }

    private suspend fun doSync(id: String) {
        if (id == "la" || _syncState.value[id]?.busy == true) return
        _syncState.value = _syncState.value + (id to CountrySyncState(busy = true))
        DebugLog.i("Sync", "синхронизация страны $id…")
        try {
            val n = stations.syncCountry(id)
            DebugLog.i("Sync", "страна $id: получено станций $n")
            _syncState.value = _syncState.value + (id to CountrySyncState())
        } catch (e: Exception) {
            DebugLog.e("Sync", "страна $id не обновлена: ${e.message}")
            _syncState.value = _syncState.value + (id to CountrySyncState(error = e.message ?: "ошибка"))
        }
    }

    /** A country that received new stations becomes a tab if there is room (max 3). */
    private suspend fun ensureSelected(code: String): String {
        val id = code.lowercase()
        if (id in selected) return ""
        if (selected.size >= 3) return " Страна не выбрана: уберите одну из трёх, чтобы увидеть её вкладку."
        val next = selected + id
        selected = next
        selection.saveSelectedRegions(next)
        selection.saveRegion(id)
        return " Страна добавлена во вкладки."
    }

    companion object {
        fun factory(container: AppContainer, app: Application): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                CountriesViewModel(
                    stations = CatalogCountryStations(container.catalogRepo),
                    selection = container.prefs,
                    readFile = { uri ->
                        withContext(Dispatchers.IO) {
                            app.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                        }
                    },
                )
            }
        }
    }
}
