package app.smradio.ui

import app.smradio.R
import app.smradio.decodeEntities
import app.smradio.playback.MediaIds
import app.smradio.playback.PlaybackService
import app.smradio.playback.SessionExtras
import app.smradio.playback.rec.RecPlayState
import app.smradio.text.UiText

/** The session as [PlayerSession] reads it, turned into what the player bar shows. Plain functions, tested on the JVM. */
internal object PlayerUiMap {
    /** a saved recording playing in the session; empty while the radio plays */
    fun recPlay(s: SessionSnapshot): RecPlayState {
        val recId = MediaIds.recordingId(s.mediaId) ?: return RecPlayState()
        return RecPlayState(
            id = recId,
            playing = s.isPlaying,
            posMs = s.positionMs.coerceAtLeast(0).toInt(),
            durMs = s.durationMs?.coerceAtLeast(0)?.toInt() ?: 0,
            error = s.error?.let { if (MediaIds.isOpened(s.mediaId)) UiText.res(fileError(it)) else UiText.res(R.string.rec_play_error, it) },
        )
    }

    /** The other app has taken its file back, or the phone does not know such a sound. */
    private fun fileError(code: String): Int = if ("_IO_" in code) R.string.file_lost else R.string.file_unread

    fun ui(s: SessionSnapshot, x: SessionExtras, off: Boolean, behindSec: Int, missedSec: Int): PlayerUi {
        val recording = MediaIds.recordingId(s.mediaId) != null
        // the session's metadata carries the song for the notification (D-144); the station's own name is in its item
        val station = if (recording) s.artist ?: s.title else s.itemTitle ?: s.title
        val title = s.title?.let { decodeEntities(it) }
        return PlayerUi(
            stationId = s.mediaId,
            stationName = station,
            // the radio: the song from the stream metadata; a saved recording: its own title
            track = if (recording) title?.takeIf { it != station } else x.track?.takeIf { it != station },
            isPlaying = s.isPlaying,
            buffering = s.playWhenReady && s.buffering,
            failed = s.mediaId != null && s.mediaId == x.errorStationId,
            reconnecting = s.playWhenReady && x.status == PlaybackService.STATUS_RECONNECTING,
            offline = s.playWhenReady && x.status == PlaybackService.STATUS_OFFLINE,
            info = streamInfo(x),
            behindSec = behindSec,
            missedSec = missedSec,
            off = !recording && off,
            offer = x.offer,
        )
    }

    /** "128K · AAC · ВЫС" */
    fun streamInfo(x: SessionExtras): UiText {
        val quality = when (x.quality) {
            "high" -> UiText.res(R.string.quality_high_short)
            "medium" -> UiText.res(R.string.quality_medium_short)
            "low" -> UiText.res(R.string.quality_low_short)
            else -> null
        }
        return UiText.Join(
            listOfNotNull(
                x.kbps.takeIf { it > 0 }?.let { UiText.Raw("${it}K") },
                x.format.takeIf { it.isNotEmpty() }?.let { UiText.Raw(it.uppercase()) },
                quality,
            ),
            " · ",
        )
    }
}
