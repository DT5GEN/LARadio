package app.smradio.playback

import app.smradio.data.QualitySetting
import app.smradio.data.Station
import app.smradio.data.Stream

/**
 * Which stream of a station to play (moved out of PlaybackService): the quality from the setting — on AUTO one step
 * lower on a slow mobile link and further down after stalls ([RecoveryPolicy.autoCap]) — then the station's streams
 * in that order ([StreamSelector]). Everything it needs comes in as functions, so it is tested on the JVM.
 */
class StreamChooser(
    private val stations: () -> List<Station>,
    private val setting: () -> QualitySetting,
    /** a mobile link under 3 Mbit/s */
    private val slowLink: () -> Boolean,
    private val autoCap: () -> Int,
) {
    fun quality(): QualityPref = when (setting()) {
        QualitySetting.HIGH -> QualityPref.HIGH
        QualitySetting.MEDIUM -> QualityPref.MEDIUM
        QualitySetting.LOW -> QualityPref.LOW
        QualitySetting.AUTO -> QualityPref.entries[((if (slowLink()) 1 else 0) + autoCap()).coerceIn(0, QualityPref.entries.size - 1)]
    }

    /** the streams of [station], the one to try first at the head */
    fun streams(station: Station): List<Stream> = StreamSelector.order(station, quality())

    fun station(id: String?): Station? = id?.let { wanted -> stations().find { it.id == wanted } }
}
