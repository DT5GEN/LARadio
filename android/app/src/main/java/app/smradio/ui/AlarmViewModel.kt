package app.smradio.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.smradio.alarm.Alarm
import app.smradio.alarm.AlarmBook
import app.smradio.alarm.AlarmTime
import app.smradio.data.Station
import app.smradio.playback.LastStation
import app.smradio.playback.QualityPref
import app.smradio.playback.StreamSelector
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The alarm on its screen: a change of one that is on sets it anew at once. */
class AlarmViewModel(
    private val book: AlarmBook,
    last: Flow<LastStation?>,
    private val stations: () -> List<Station>,
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    /** The alarm; before a station is chosen it has the one that played last. */
    val alarm: StateFlow<Alarm> = combine(book.items, last) { all, l -> withStation(main(all), l?.stationId) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, withStation(main(book.items.value), null))

    /** "ten minutes more" that has not rung yet */
    val again: StateFlow<Alarm?> = book.items.map { all -> all.find { it.id == AlarmBook.AGAIN } }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private fun main(all: List<Alarm>) = all.find { it.id != AlarmBook.AGAIN } ?: Alarm()

    private fun withStation(a: Alarm, id: String?): Alarm {
        if (a.stationId != null || id == null) return a
        return stations().find { it.id == id }?.let { stationOf(a, it) } ?: a
    }

    private fun stationOf(a: Alarm, s: Station) =
        a.copy(stationId = s.id, stationName = s.name, streams = StreamSelector.order(s, QualityPref.MEDIUM).map { it.url }.take(MAX_STREAMS))

    fun change(f: (Alarm) -> Alarm) {
        val a = f(alarm.value)
        if (a != alarm.value) book.save(if (a.enabled) AlarmTime.enable(a, now()) else a)
    }

    fun setStation(s: Station) = change { stationOf(it, s) }
    fun setEnabled(on: Boolean) = book.save(if (on) AlarmTime.enable(alarm.value, now()) else AlarmTime.disable(alarm.value))
    fun cancelAgain() { again.value?.let { book.save(AlarmTime.disable(it)) } }

    /** Written down, so that the trial rings with what is on the screen. */
    fun keep() = book.save(alarm.value)

    companion object {
        private const val MAX_STREAMS = 4
        fun factory(app: app.smradio.App): ViewModelProvider.Factory = viewModelFactory {
            initializer { AlarmViewModel(app.alarms, app.container.prefs.lastStation, { app.container.network.catalog.full.stations }) }
        }
    }
}

/** What the lines that lead to the alarm say: the time it rings at next, null when it is off. */
@Composable
internal fun AlarmViewModel.shownTime(): String? {
    val a by alarm.collectAsState()
    val more by again.collectAsState()
    val now = more ?: a.takeIf { it.enabled } ?: return null
    return now.due?.let { SimpleDateFormat("HH:mm", Locale.US).format(Date(it)) }
}
