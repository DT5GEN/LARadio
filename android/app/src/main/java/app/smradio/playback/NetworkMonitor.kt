package app.smradio.playback

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler

/** Thin wrapper over ConnectivityManager (needs ACCESS_NETWORK_STATE). */
class NetworkMonitor(context: Context) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)

    private fun caps(): NetworkCapabilities? = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }

    val isOnline: Boolean
        get() = caps()?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

    val isCellular: Boolean
        get() = caps()?.let {
            it.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
                !it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !it.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        } == true

    /** Wi-Fi and the like, where megabytes are not counted. */
    val isUnmetered: Boolean
        get() = isOnline && caps()?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true

    /** System estimate of downstream speed, 0 = unknown. */
    val downKbps: Int get() = caps()?.linkDownstreamBandwidthKbps ?: 0

    /** One line for the log: transport, validation, speed estimate. */
    fun describe(): String {
        val c = caps() ?: return "нет активной сети"
        val t = when {
            c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "мобильная"
            c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            c.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "другая"
        }
        val vpn = if (c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) "+VPN" else ""
        val ok = if (c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) "проверена" else "НЕ проверена"
        val metered = if (c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) "безлимит" else "лимитная"
        return "$t$vpn, $ok, $metered, ↓${c.linkDownstreamBandwidthKbps} кбит/с ↑${c.linkUpstreamBandwidthKbps} кбит/с"
    }

    /** [onChange] runs on [handler]'s thread each time the default network (re)appears or changes. */
    fun listen(handler: Handler, onChange: () -> Unit): ConnectivityManager.NetworkCallback {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                onChange()
            }
        }
        cm.registerDefaultNetworkCallback(callback, handler)
        return callback
    }

    fun stopListening(callback: ConnectivityManager.NetworkCallback) {
        runCatching { cm.unregisterNetworkCallback(callback) }
    }
}
