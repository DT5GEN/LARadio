package app.smradio.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.smradio.AppContainer
import app.smradio.BackgroundPolicy
import app.smradio.data.ScanState
import app.smradio.data.SettingsRepository
import app.smradio.data.StationCatalog
import app.smradio.data.StationScan
import app.smradio.debug.DebugLog
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The station check (in the background and on demand), hiding unavailable stations, and sending the log: the
 * settings and the log screens. Tested on the JVM with fakes ([DiagnosticsViewModelTest]).
 */
class DiagnosticsViewModel(
    private val scanner: StationScan,
    private val stations: StationCatalog,
    private val settings: SettingsRepository,
    selectedRegions: Flow<List<String>>,
    /** is the app on screen: the background check runs only then ([BackgroundPolicy]) */
    private val visible: StateFlow<Boolean>,
    /** opens the share sheet with the last [minutes] of the log */
    private val shareLogFor: (minutes: Int) -> Unit,
) : ViewModel() {
    val scan: StateFlow<ScanState> = scanner.state
    private var regions: Set<String> = DEFAULT_REGIONS

    init {
        viewModelScope.launch {
            settings.settings.map { it.hideDead }.distinctUntilChanged().collect { stations.hideDead = it }
        }
        viewModelScope.launch { selectedRegions.collect { regions = it.toSet() } }
        viewModelScope.launch {
            // first pass shortly after start, then every 15 minutes: only stations not checked in the last 12 hours
            delay(FIRST_SCAN_MS)
            while (true) {
                // only while the app is on screen: in the background it is CPU the system punishes (BackgroundPolicy)
                if (settings.settings.value.healthScan && !scanner.running && BackgroundPolicy.healthScan(visible.value)) start(false)
                delay(SCAN_EVERY_MS)
            }
        }
    }

    private fun start(force: Boolean) {
        if (settings.settings.value.healthScan || force) scanner.start(regions, force)
    }

    fun scanNow() { DebugLog.i("UI", "нажато: проверить станции сейчас"); scanner.start(regions, true) }
    fun stopScan() = scanner.stop()

    fun setHealthScan(on: Boolean) {
        DebugLog.i("UI", "фоновая проверка станций: $on")
        settings.update { it.copy(healthScan = on) }
        if (on) start(false) else scanner.stop()
    }

    fun setHideDead(on: Boolean) {
        DebugLog.i("UI", "скрывать недоступные: $on")
        stations.hideDead = on
        settings.update { it.copy(hideDead = on) }
    }

    fun shareLog(minutes: Int) {
        DebugLog.i("UI", "нажато: отправить журнал ($minutes мин)")
        try {
            shareLogFor(minutes)
        } catch (e: Exception) {
            DebugLog.e("Debug", "не удалось открыть отправку журнала", e)
        }
    }

    companion object {
        const val FIRST_SCAN_MS = 20_000L
        const val SCAN_EVERY_MS = 15 * 60_000L
        private val DEFAULT_REGIONS = setOf("la", "es", "se")

        fun factory(container: AppContainer, context: Context): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                DiagnosticsViewModel(
                    container.health, container.catalogRepo, container.settingsRepository, container.prefs.selectedRegions,
                    container.visibility.visible,
                ) { minutes -> DebugLog.share(context, minutes, container.debugHeader()) }
            }
        }
    }
}
