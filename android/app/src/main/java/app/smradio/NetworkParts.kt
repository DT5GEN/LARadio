package app.smradio

import android.content.Context
import app.smradio.data.CatalogRepository
import app.smradio.data.FallbackDns
import app.smradio.data.ProxyFallbackInterceptor
import app.smradio.data.ProxyRouter
import app.smradio.playback.NetworkMonitor
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** The network and the stations found through it. */
class NetworkParts(context: Context) {
    /** hidden feature: stations blocked for the user go through his own proxy (see ProxyRouter) */
    val proxy = ProxyRouter(context)
    val http: OkHttpClient = OkHttpClient.Builder()
        .dns(FallbackDns(OkHttpClient()))
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .addInterceptor(ProxyFallbackInterceptor(proxy))
        .build()
        .also { proxy.base = it }
    val monitor = NetworkMonitor(context)
    val catalog = CatalogRepository(context, http).also { r ->
        proxy.indexStations(r.full)
        r.onComposed = { proxy.indexStations(it) }
    }
}
