package app.smradio

import app.smradio.skins.HeaderCountryStore
import app.smradio.skins.HeaderCountry
import app.smradio.skins.CountryPhotos
import android.content.Context
import app.smradio.skins.CommonsPhotoRepository
import app.smradio.skins.CommonsVideoRepository
import app.smradio.skins.VideoPlayers

/** The pictures of the header, loaded only while a look with photos is chosen (D-151): Los Angeles or the country listened to. */
class HeaderParts(context: Context, network: NetworkParts, store: HeaderCountryStore) {
    private val places by lazy { CountryPhotos.decode(context.assets.open("photo-places.json").bufferedReader().use { it.readText() }) }
    val photos = CommonsPhotoRepository(context, network.http, { places })
    val country by lazy { HeaderCountry(store) { places.has(it) } }
    /** short videos of some places in an open photo (D-176), only over Wi-Fi */
    val videos = CommonsVideoRepository(context, network.http, unmetered = { network.monitor.isUnmetered })
    val videoPlayers = VideoPlayers(context, network.http)
}
