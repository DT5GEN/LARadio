package app.smradio.playback

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import app.smradio.debug.DebugLog

/** Logs every change of the default network: type, validation, speed estimates. */
class NetworkLog(private val context: Context, private val monitor: NetworkMonitor) {
    // the system calls back every few seconds as its speed guess moves: log only real changes
    private val filter = NetLogFilter()

    fun start() {
        try {
            context.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = DebugLog.i("Net", "сеть доступна: ${monitor.describe()}")
                override fun onLost(network: Network) = DebugLog.w("Net", "сеть потеряна")
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    val d = monitor.describe()
                    if (filter.shouldLog(d)) DebugLog.i("Net", "параметры сети: $d")
                }
            })
        } catch (t: Throwable) {
            DebugLog.e("Net", "не удалось следить за сетью", t)
        }
    }
}
