package app.smradio.playback

import kotlin.random.Random

/**
 * No network: the listener's own recordings are offered instead of the silence, and the radio again once the network is
 * back (D-229). Nothing is switched by itself. Asked again and again with what is going on now.
 */
class OfflineOffer {
    enum class Offer { NONE, RECORDINGS, RADIO }

    var offer = Offer.NONE
        private set
    private var silentSince: Long? = null
    /** the recordings were switched on while they were offered */
    private var instead = false

    /**
     * [recording]: a saved recording is what plays. [wanted]: the radio is on, or was paused only for the network.
     * [silent]: nothing is left to play, the stock of the broadcast included.
     */
    fun tick(nowMs: Long, recording: Boolean, wanted: Boolean, silent: Boolean, online: Boolean, hasRecordings: Boolean): Offer {
        if (recording) {
            if (offer == Offer.RECORDINGS) instead = true
            silentSince = null
            offer = if (instead && online) Offer.RADIO else Offer.NONE
            return offer
        }
        instead = false
        if (!wanted || !silent || online) {
            silentSince = null
            offer = Offer.NONE
            return offer
        }
        val since = silentSince ?: nowMs.also { silentSince = it }
        offer = if (hasRecordings && nowMs - since >= SILENCE_MS) Offer.RECORDINGS else Offer.NONE
        return offer
    }

    /** A recording as the order needs it. */
    class Own(val id: String, val stationId: String?, val genres: List<String>)

    companion object {
        const val SILENCE_MS = 30_000L

        /** All of [list] in a random order: the recordings of the silent station first, then of its genres, then the rest. */
        fun order(list: List<Own>, stationId: String?, genres: List<String>, random: Random = Random.Default): List<String> =
            list.shuffled(random).sortedBy { r ->
                if (stationId != null && r.stationId == stationId) 0 else if (r.genres.any { it in genres }) 1 else 2
            }.map { it.id }
    }
}
