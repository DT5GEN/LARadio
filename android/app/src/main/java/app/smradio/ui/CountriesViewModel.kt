package app.smradio.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.smradio.AppContainer
import app.smradio.R
import app.smradio.data.CatalogCountryStations
import app.smradio.data.CountrySelection
import app.smradio.data.CountryStations
import app.smradio.data.UserError
import app.smradio.data.userText
import app.smradio.debug.DebugLog
import app.smradio.text.UiText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** State of "update the stations of this country". */
data class CountrySyncState(val busy: Boolean = false, val error: UiText? = null)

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
    private val _userMsg = MutableStateFlow<Pair<UiText, Boolean>?>(null)
    val userMsg: StateFlow<Pair<UiText, Boolean>?> = _userMsg.asStateFlow()
    private val _userBusy = MutableStateFlow(false)
    val userBusy: StateFlow<Boolean> = _userBusy.asStateFlow()

    private var selected: List<String> = emptyList()

    init {
        viewModelScope.launch { selection.selectedRegions.collect { selected = it } }
        viewModelScope.launch { autoSync() }
    }

    fun clearUserMsg() { _userMsg.value = null }

    fun syncCountry(id: String) { viewModelScope.launch { doSync(id) } }

    /** A tab was opened: the first download may have failed (no network then), so an empty country is tried again. */
    fun syncIfEmpty(id: String) { if (stations.syncInfo.value[id] == null) syncCountry(id) }

    fun syncAllCountries() { viewModelScope.launch { selected.forEach { doSync(it) } } }

    /** Tick / untick a country (at most 3, at least 1). A newly ticked country is downloaded right away. */
    fun toggleCountry(id: String) {
        val cur = selected
        val next = (CountryTabs.toggle(cur, id) as? CountryTabs.Toggle.Changed)?.next ?: return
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

    /** A guest country joins the three: in the place of [instead], or at the end while there is room ([CountryTabs.add]). */
    fun addToMine(id: String, instead: String?, done: () -> Unit) {
        val cur = selected
        val next = CountryTabs.add(cur, id, instead) ?: return
        selected = next
        DebugLog.i("UI", "страны: ${cur.joinToString()} → ${next.joinToString()} (из адресной строки)")
        viewModelScope.launch {
            selection.saveSelectedRegions(next)
            selection.saveRegion(id)
            done()
            syncIfEmpty(id)
        }
    }

    /**
     * The star of a country: a favourite goes, another joins, in the place of [instead] when there are three already. What
     * is open stays open.
     */
    fun star(id: String, instead: String?) {
        val cur = selected
        val next = if (id in cur) (CountryTabs.toggle(cur, id) as? CountryTabs.Toggle.Changed)?.next else CountryTabs.add(cur, id, instead)
        if (next == null) return
        selected = next
        DebugLog.i("UI", "страны: ${cur.joinToString()} → ${next.joinToString()} (звёздочка)")
        viewModelScope.launch {
            selection.saveSelectedRegions(next)
            if (id in next) syncIfEmpty(id)
        }
    }

    /** Updates the stations of [ids], one country after another, and tells in [userMsg] how it goes and what came of it. */
    fun refresh(ids: List<String>) {
        val real = ids.distinct() - "la"
        if (_userBusy.value) return
        if (real.isEmpty()) { _userMsg.value = UiText.res(R.string.countries_la_update) to false; return }
        viewModelScope.launch {
            _userBusy.value = true
            try {
                var failed = false
                val said = real.map { id ->
                    val name = AllCountries.entries.find { it.id == id }?.name ?: id
                    _userMsg.value = UiText.res(R.string.countries_updating_one, name) to false
                    doSync(id)
                    // the daily update may be at this country already
                    val end = _syncState.first { it[id]?.busy != true }[id]
                    val error = end?.error
                    if (error != null) { failed = true; UiText.res(R.string.countries_said, name, error) }
                    else UiText.res(R.string.countries_said, name, UiText.res(R.string.countries_count, stations.syncInfo.value[id]?.second ?: 0))
                }
                _userMsg.value = UiText.Join(said, " · ") to failed
            } finally {
                _userBusy.value = false
            }
        }
    }

    /** Manual form: checks that the stream really plays, then saves the station. */
    fun addManualStation(code: String, name: String, address: String, genre: String, freq: String) {
        busy(UiText.res(R.string.countries_checking), "станция не добавлена", R.string.countries_not_added) {
            if (name.isBlank()) throw UserError(UiText.res(R.string.countries_error_no_name), "нет названия")
            val n = stations.addManual(code, name.trim(), address, genre, freq)
            if (n == 0) UiText.res(R.string.countries_station_exists) to true
            else UiText.Join(listOfNotNull(UiText.res(R.string.countries_station_added, name.trim()), whereToFind(code))) to false
        }
    }

    /** File import (Radio Browser json / m3u / pls / xspf) into the chosen country. */
    fun importStationsFile(code: String, uri: Uri) {
        busy(UiText.res(R.string.countries_reading_file), "импорт не удался", R.string.countries_import_failed) {
            val text = readFile(uri) ?: throw UserError(UiText.res(R.string.countries_file_unreadable), "файл не открывается")
            val n = stations.importText(code, text)
            val head = if (n == 0) UiText.res(R.string.countries_import_all_known) else UiText.res(R.string.countries_imported, n)
            UiText.Join(listOfNotNull(head, whereToFind(code))) to false
        }
    }

    /** [errorRes] is a resource with one argument, the reason. */
    private fun busy(progress: UiText, logText: String, errorRes: Int, work: suspend () -> Pair<UiText, Boolean>) {
        if (_userBusy.value) return
        viewModelScope.launch {
            _userBusy.value = true
            _userMsg.value = progress to false
            try {
                _userMsg.value = work()
            } catch (e: Exception) {
                DebugLog.e("User", "$logText: ${e.message}")
                _userMsg.value = UiText.res(errorRes, e.userText(UiText.res(R.string.error_generic))) to true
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
            _syncState.value = _syncState.value + (id to CountrySyncState(error = e.userText(UiText.res(R.string.error_generic))))
        }
    }

    /** New stations of a country that is not among the favourites: the app does not change those itself. */
    private fun whereToFind(code: String): UiText? = UiText.res(R.string.countries_not_mine).takeIf { code.lowercase() !in selected }

    companion object {
        fun factory(container: AppContainer, app: Application): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                CountriesViewModel(
                    stations = CatalogCountryStations(container.network.catalog),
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
