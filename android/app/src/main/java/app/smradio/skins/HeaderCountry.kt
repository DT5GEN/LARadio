package app.smradio.skins

import app.smradio.debug.DebugLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whose photos the header is to show (D-227). The playback service tells what sounds; a country counts when it is one of
 * the listener's tabs and there are photos of it. The choice of the settings can hold it at Los Angeles.
 */
class HeaderCountry(private val store: HeaderCountryStore, private val hasPhotos: (String) -> Boolean) {
    private val listening = CountryListening()
    private var counting: String? = null

    private val _current = MutableStateFlow(now())
    /** the country the photos are wanted of */
    val current: StateFlow<String> = _current.asStateFlow()

    var follow: Boolean
        get() = store.photosFollow
        set(v) {
            store.photosFollow = v
            _current.value = now()
            DebugLog.i("Skin", "фото шапки: ${if (v) "страна, которую слушаю" else "Лос-Анджелес"}")
        }

    private fun now(): String = store.heardCountry.takeIf { store.photosFollow && hasPhotos(it) } ?: LOS_ANGELES

    /** [country]: of the station that sounds now, null for silence and for recordings; [tabs]: the listener's countries. */
    fun tick(nowMs: Long, country: String?, tabs: List<String>) {
        if (country != null && country != counting) {
            counting = country
            if (country in tabs && country != store.heardCountry) DebugLog.i("Skin", "страна «$country» звучит: через ${CountryListening.NEEDED_MS / 60_000} мин фото шапки будут её")
        }
        val heard = listening.tick(nowMs, country) ?: return
        if (heard == store.heardCountry) return
        if (heard !in tabs) return DebugLog.i("Skin", "страны «$heard» нет среди выбранных: фото шапки прежние")
        if (!hasPhotos(heard)) return DebugLog.i("Skin", "для страны «$heard» нет мест: фото шапки прежние")
        DebugLog.i("Skin", "фото шапки: ${store.heardCountry} → $heard")
        store.heardCountry = heard
        _current.value = now()
    }
}
