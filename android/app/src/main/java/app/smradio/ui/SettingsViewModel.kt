package app.smradio.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.smradio.AppContainer
import app.smradio.data.BufferProfile
import app.smradio.data.QualitySetting
import app.smradio.data.Settings
import app.smradio.data.SettingsRepository
import app.smradio.data.SleepControl
import app.smradio.debug.DebugLog
import kotlinx.coroutines.flow.StateFlow

/** Settings screen: playback quality, buffer, CRT style, REC mode, debug mode, sleep timer. */
class SettingsViewModel(
    private val repo: SettingsRepository,
    private val sleep: SleepControl,
) : ViewModel() {
    val settings: StateFlow<Settings> = repo.settings
    val sleepEnd: StateFlow<Long?> = sleep.endAtMs

    fun setQuality(quality: QualitySetting) = repo.update { it.copy(quality = quality) }
    fun setBuffer(buffer: BufferProfile) = repo.update { it.copy(buffer = buffer) }
    fun setCrt(level: Int) = repo.update { it.copy(crt = level) }
    fun setCrtBand(on: Boolean) {
        DebugLog.i("Settings", "бегущая полоса: ${if (on) "вкл" else "выкл"}")
        repo.update { it.copy(crtBand = on) }
    }
    fun setCrtJumps(on: Boolean) {
        DebugLog.i("Settings", "прыжки кадра: ${if (on) "вкл" else "выкл"}")
        repo.update { it.copy(crtJumps = on) }
    }
    fun setCountriesButton(shown: Boolean) {
        DebugLog.i("Settings", "«Выбрать страны» на главном экране: ${if (shown) "показывать" else "скрыть"}")
        repo.update { it.copy(countriesButton = shown) }
    }
    fun setFavoritesWorld(on: Boolean) {
        DebugLog.i("Settings", "избранное: ${if (on) "весь мир" else "страна"}")
        repo.update { it.copy(favoritesWorld = on) }
    }
    fun setBigLyrics(on: Boolean) = repo.update { it.copy(bigLyrics = on) }
    fun setRecMode(mode: Int) = repo.update { it.copy(recMode = mode) }

    fun setDebug(on: Boolean) {
        DebugLog.i("UI", "режим отладки: $on")
        repo.update { it.copy(debug = on) }
    }

    /** minutes = 0 turns the sleep timer off. */
    fun setSleepTimer(minutes: Int) {
        if (minutes <= 0) sleep.cancel() else sleep.start(minutes)
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { SettingsViewModel(container.settingsRepository, container.sleep) }
        }
    }
}
