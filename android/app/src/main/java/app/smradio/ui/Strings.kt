package app.smradio.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.smradio.R

/**
 * UI strings of the player and the main screen, from res/values/strings.xml (a second language is a second values
 * folder). Read in composition: `T.LIVE` keeps call sites short.
 */
internal object T {
    val TAGLINE: String @Composable get() = stringResource(R.string.tagline)
    val FAVORITES: String @Composable get() = stringResource(R.string.favorites)
    val GENRES: String @Composable get() = stringResource(R.string.genres)
    val STATIONS_SUFFIX: String @Composable get() = stringResource(R.string.stations_suffix)
    val PICK_STATION: String @Composable get() = stringResource(R.string.pick_station)
    val UNAVAILABLE: String @Composable get() = stringResource(R.string.unavailable)
    val OFFICIAL: String @Composable get() = stringResource(R.string.official_player)
    val BACK: String @Composable get() = stringResource(R.string.back)
    val BACK_CAPS: String @Composable get() = stringResource(R.string.back_caps)
    val CONNECTING: String @Composable get() = stringResource(R.string.connecting)
    val LIVE: String @Composable get() = stringResource(R.string.live)
    val ON_AIR: String @Composable get() = stringResource(R.string.on_air)
    val FROM_BUFFER: String @Composable get() = stringResource(R.string.from_buffer)
    val PAUSED: String @Composable get() = stringResource(R.string.paused)
    val HOLD_FOR_LIVE: String @Composable get() = stringResource(R.string.hold_for_live)
    val NO_STREAM: String @Composable get() = stringResource(R.string.no_stream)
    val SETTINGS: String @Composable get() = stringResource(R.string.settings)
    val RECORDINGS: String @Composable get() = stringResource(R.string.recordings)
    val CAR: String @Composable get() = stringResource(R.string.car)
    val LOS_ANGELES: String @Composable get() = stringResource(R.string.los_angeles)
    val RECONNECTING: String @Composable get() = stringResource(R.string.reconnecting)
    val OFFLINE: String @Composable get() = stringResource(R.string.offline)
    val EMPTY_COUNTRY: String @Composable get() = stringResource(R.string.empty_country)
    val REC_SOURCE: String @Composable get() = stringResource(R.string.rec_source_name)
    val REC_INFO: String @Composable get() = stringResource(R.string.rec_info)
    val CRASH_TITLE: String @Composable get() = stringResource(R.string.crash_title)
    val CRASH_TEXT: String @Composable get() = stringResource(R.string.crash_text)
    val SEND_REPORT: String @Composable get() = stringResource(R.string.send_report)
    val CLOSE: String @Composable get() = stringResource(R.string.close)
    val REC: String @Composable get() = stringResource(R.string.rec_button)
    val STOP: String @Composable get() = stringResource(R.string.rec_stop)
    val NOW: String @Composable get() = stringResource(R.string.rec_now)
    val STOP_BACKGROUND: String @Composable get() = stringResource(R.string.rec_stop_background)
    val LYRICS: String @Composable get() = stringResource(R.string.lyrics_button)
    val LYRICS_TAB: String @Composable get() = stringResource(R.string.lyrics_tab)
    val BUFFER: String @Composable get() = stringResource(R.string.info_buffer_label)
    val SLEEP: String @Composable get() = stringResource(R.string.info_sleep_label)
    val WAITING: String @Composable get() = stringResource(R.string.rec_waiting_short)
    val BACK_TO_RADIO: String @Composable get() = stringResource(R.string.back_to_radio)
    @Composable fun bufferValue(sec: Int): String = stringResource(R.string.info_buffer_value, sec)
    @Composable fun sleepValue(min: Int, sec: Int): String = stringResource(R.string.info_sleep_value, min, sec)
    @Composable fun missed(min: Int): String = stringResource(R.string.paused_missed, min)
    @Composable fun recording(time: String): String = stringResource(R.string.info_recording, time)
    @Composable fun waitingSong(time: String): String = stringResource(R.string.info_waiting_song, time)
    @Composable fun nowPlaying(title: String): String = stringResource(R.string.info_now_playing, title)
    @Composable fun background(title: String): String = stringResource(R.string.info_background, title)
}
