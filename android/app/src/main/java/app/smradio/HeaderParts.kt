package app.smradio

import android.content.Context
import app.smradio.skins.CommonsPhotoRepository
import app.smradio.skins.CommonsVideoRepository
import app.smradio.skins.VideoPlayers

/** The pictures of Los Angeles in the header, loaded only once a look with photos is chosen (D-151). */
class HeaderParts(context: Context, network: NetworkParts) {
    val photos = CommonsPhotoRepository(context, network.http)
    /** short videos of some places in an open photo (D-176), only over Wi-Fi */
    val videos = CommonsVideoRepository(context, network.http, unmetered = { network.monitor.isUnmetered })
    val videoPlayers = VideoPlayers(context, network.http)
}
