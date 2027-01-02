package app.smradio.playback

import android.os.Bundle
import app.smradio.playback.rec.AirStream

/**
 * What the service publishes beside the player for the screens: the session extras. One place for the keys, used
 * by [PlaybackService] to send and by the player screen ([app.smradio.ui.MediaSessionLink]) to read.
 */
data class SessionExtras(
    /** the station all of whose streams failed */
    val errorStationId: String? = null,
    val status: String = PlaybackService.STATUS_OK,
    val kbps: Int = 0,
    val format: String = "",
    /** the song heard now, from the stream metadata (null: jingle, ad, no titles) */
    val track: String? = null,
    /** what is offered while there is no network, and after it */
    val offer: OfflineOffer.Offer = OfflineOffer.Offer.NONE,
) {
    /** What the stream itself says of its format comes before the [listed] one: "hls" is no codec. */
    fun with(air: AirStream, listed: String) = copy(kbps = air.kbps, format = air.codec.ifEmpty { listed })

    fun toBundle(): Bundle = Bundle().apply {
        putString(PlaybackService.EXTRA_ERROR_STATION, errorStationId)
        putString(PlaybackService.EXTRA_STATUS, status)
        putInt(PlaybackService.EXTRA_KBPS, kbps)
        putString(PlaybackService.EXTRA_FORMAT, format)
        putString(PlaybackService.EXTRA_TRACK, track)
        putString(PlaybackService.EXTRA_OFFER, offer.name)
    }

    companion object {
        fun from(b: Bundle) = SessionExtras(
            errorStationId = b.getString(PlaybackService.EXTRA_ERROR_STATION),
            status = b.getString(PlaybackService.EXTRA_STATUS) ?: PlaybackService.STATUS_OK,
            kbps = b.getInt(PlaybackService.EXTRA_KBPS, 0),
            format = b.getString(PlaybackService.EXTRA_FORMAT) ?: "",
            track = b.getString(PlaybackService.EXTRA_TRACK),
            offer = OfflineOffer.Offer.entries.find { it.name == b.getString(PlaybackService.EXTRA_OFFER) } ?: OfflineOffer.Offer.NONE,
        )
    }
}
