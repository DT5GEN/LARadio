package app.smradio.data

import android.content.Context
import app.smradio.debug.DebugLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Credentials
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.net.Authenticator
import java.net.InetSocketAddress
import java.net.PasswordAuthentication
import java.net.Proxy
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** One way out: socks5://host:port, http://host:port, optionally with user:pass@. */
@Serializable
data class ProxyProfile(val name: String, val url: String)

/** mode: 0 off, 1 auto (direct first, proxy when the station cannot be reached), 2 always through the proxy. */
@Serializable
data class ProxyConfig(val mode: Int = 0, val profiles: List<ProxyProfile> = emptyList())

/**
 * Hidden "administrator" feature: some stations are blocked by the user's provider (or refuse his country). With a proxy
 * configured (a local SOCKS port of a VPN client, a server of his own, the embedded core later) such a station is opened
 * directly first, and through the proxy when that fails. The decision is remembered per host for a few hours.
 */
class ProxyRouter(context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val serializer = ListSerializer(ProxyProfile.serializer())
    private val file = File(context.filesDir, "proxy.json")

    private val _config = MutableStateFlow(load())
    val config: StateFlow<ProxyConfig> get() = _config

    /** the plain client of the app; proxied clients are derived from it (without this interceptor) */
    @Volatile var base: OkHttpClient? = null

    private class Route(val profile: Int, val until: Long)

    private val routes = ConcurrentHashMap<String, Route>()
    private val clients = ConcurrentHashMap<Int, Pair<String, OkHttpClient>>()
    private val watcher = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "proxy-watch").apply { isDaemon = true } }

    class Parsed(val type: Proxy.Type, val host: String, val port: Int, val user: String?, val pass: String?)

    init {
        // SOCKS5 user / password: java.net asks the default Authenticator
        try {
            Authenticator.setDefault(object : Authenticator() {
                override fun getPasswordAuthentication(): PasswordAuthentication? {
                    val host = requestingHost ?: return null
                    for (p in _config.value.profiles) {
                        val x = parse(p.url) ?: continue
                        if (x.type == Proxy.Type.SOCKS && x.user != null && (x.host == host || x.port == requestingPort)) {
                            return PasswordAuthentication(x.user, (x.pass ?: "").toCharArray())
                        }
                    }
                    return null
                }
            })
        } catch (_: Throwable) { }
    }

    private fun load(): ProxyConfig = try {
        if (file.exists()) json.decodeFromString(ProxyConfig.serializer(), file.readText()) else ProxyConfig()
    } catch (t: Throwable) {
        ProxyConfig()
    }

    @Synchronized
    private fun save(c: ProxyConfig) {
        _config.value = c
        clients.clear()
        routes.clear()
        try { file.writeText(json.encodeToString(ProxyConfig.serializer(), c)) } catch (_: Throwable) { }
    }

    fun setMode(m: Int) {
        DebugLog.i("Route", "режим прокси: ${listOf("выкл", "авто", "всегда")[m.coerceIn(0, 2)]}")
        save(_config.value.copy(mode = m.coerceIn(0, 2)))
    }

    /** Returns an error text or null. */
    fun add(name: String, url: String): String? {
        val p = parse(url.trim()) ?: return "Не разобрать адрес. Пример: socks5://127.0.0.1:10808"
        val n = name.trim().ifEmpty { "${p.host}:${p.port}" }
        DebugLog.i("Route", "добавлен прокси «$n» (${p.type} ${p.host}:${p.port})")
        save(_config.value.copy(profiles = _config.value.profiles + ProxyProfile(n, url.trim())))
        return null
    }

    fun remove(index: Int) {
        val l = _config.value.profiles
        if (index !in l.indices) return
        DebugLog.i("Route", "удалён прокси «${l[index].name}»")
        save(_config.value.copy(profiles = l.filterIndexed { i, _ -> i != index }))
    }

    fun active() = _config.value.mode != 0 && _config.value.profiles.isNotEmpty()

    fun summary(): String {
        val c = _config.value
        val mode = listOf("выкл", "авто", "всегда")[c.mode.coerceIn(0, 2)]
        val via = routes.values.count { it.profile >= 0 }
        return "Прокси: режим $mode, профилей ${c.profiles.size}, хостов через прокси $via"
    }

    fun parse(url: String): Parsed? = try {
        val u = URI(url)
        val scheme = u.scheme?.lowercase() ?: return null
        val type = when (scheme) {
            "socks5", "socks", "socks5h" -> Proxy.Type.SOCKS
            "http", "https" -> Proxy.Type.HTTP
            else -> return null
        }
        val host = u.host ?: return null
        val port = if (u.port > 0) u.port else if (type == Proxy.Type.SOCKS) 1080 else 8080
        val ui = u.userInfo
        val user = ui?.substringBefore(':')?.takeIf { it.isNotEmpty() }
        val pass = if (ui != null && ui.contains(':')) ui.substringAfter(':') else null
        Parsed(type, host, port, user, pass)
    } catch (_: Throwable) {
        null
    }

    fun bypass(host: String): Boolean {
        if (host == "localhost" || host.startsWith("127.") || host.startsWith("10.") || host.startsWith("192.168.")) return true
        return _config.value.profiles.any { parse(it.url)?.host == host }
    }

    // ---- routing decisions

    /** Order in which the ways out are tried for [host]: [DIRECT] or a profile index. */
    fun attempts(host: String): List<Int> {
        val c = _config.value
        val all = c.profiles.indices.toList()
        if (c.mode == 2) return all
        val r = routes[host]?.takeIf { it.until > System.currentTimeMillis() }
        return when {
            r == null -> listOf(DIRECT) + all
            r.profile >= 0 -> listOf(r.profile) + DIRECT + all.filter { it != r.profile }
            else -> all + DIRECT
        }
    }

    fun directFailed(host: String) {
        val had = routes[host]?.takeIf { it.until > System.currentTimeMillis() }
        if (had == null) {
            routes[host] = Route(-2, System.currentTimeMillis() + 30 * 60_000L)
            DebugLog.i("Route", "$host напрямую не открывается — дальше пробую через прокси")
        }
    }

    fun success(host: String, attempt: Int) {
        if (attempt == DIRECT) {
            if (routes.remove(host) != null) DebugLog.i("Route", "$host снова открывается напрямую")
            return
        }
        val prev = routes[host]
        routes[host] = Route(attempt, System.currentTimeMillis() + 6 * 3_600_000L)
        if (prev == null || prev.profile != attempt) {
            DebugLog.i("Route", "$host открыт через прокси «${_config.value.profiles.getOrNull(attempt)?.name}»")
        }
    }

    private fun clientFor(i: Int): OkHttpClient? {
        val p = _config.value.profiles.getOrNull(i) ?: return null
        clients[i]?.let { if (it.first == p.url) return it.second }
        val x = parse(p.url) ?: return null
        val b = base ?: return null
        val builder = b.newBuilder()
        builder.interceptors().clear() // no recursion into the router
        builder.proxy(Proxy(x.type, InetSocketAddress.createUnresolved(x.host, x.port)))
        builder.connectTimeout(8, TimeUnit.SECONDS)
        if (x.type == Proxy.Type.HTTP && x.user != null) {
            builder.proxyAuthenticator { _, response ->
                response.request.newBuilder().header("Proxy-Authorization", Credentials.basic(x.user, x.pass ?: "")).build()
            }
        }
        val c = builder.build()
        clients[i] = p.url to c
        return c
    }

    /** Runs [req] through profile [i]; cancelled together with [parent]. */
    fun execute(i: Int, req: Request, parent: Call): Response {
        val client = clientFor(i) ?: throw IOException("прокси недоступен")
        val inner = client.newCall(req)
        val w = watcher.scheduleWithFixedDelay({ if (parent.isCanceled()) inner.cancel() }, 250, 250, TimeUnit.MILLISECONDS)
        try {
            return inner.execute()
        } finally {
            w.cancel(false)
        }
    }

    /** For the admin screen: opens a test page through the profile; returns a one-line verdict. Blocking. */
    fun test(i: Int): String {
        val client = clientFor(i) ?: return "✗ не удалось создать подключение"
        val t0 = System.currentTimeMillis()
        return try {
            val ok = client.newCall(Request.Builder().url("https://www.gstatic.com/generate_204").build()).execute().use { it.code in 200..299 }
            val ms = System.currentTimeMillis() - t0
            if (!ok) return "✗ ответ не 2xx за $ms мс"
            val where = try {
                client.newCall(Request.Builder().url("http://ip-api.com/line/?fields=countryCode,query").build()).execute().use { r ->
                    r.body?.string()?.trim()?.lines()?.joinToString(" · ")
                }
            } catch (_: Throwable) { null }
            "✓ работает, $ms мс" + (where?.let { " · выход: $it" } ?: "")
        } catch (e: Throwable) {
            "✗ ${e.javaClass.simpleName}: ${e.message?.take(120)}"
        }
    }

    companion object {
        const val DIRECT = -1
    }
}

/** Application-level interceptor: tries the ways out in the order the router suggests. */
class ProxyFallbackInterceptor(private val router: ProxyRouter) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        val host = req.url.host
        if (!router.active() || router.bypass(host)) return chain.proceed(req)
        val attempts = router.attempts(host)
        var lastErr: IOException? = null
        for ((n, a) in attempts.withIndex()) {
            val last = n == attempts.lastIndex
            if (chain.call().isCanceled()) throw IOException("Canceled")
            try {
                val resp = if (a == ProxyRouter.DIRECT) {
                    // short connect timeout while another way out exists, so a blocked host does not hold the player
                    (if (!last) chain.withConnectTimeout(4, TimeUnit.SECONDS) else chain).proceed(req)
                } else {
                    router.execute(a, req, chain.call())
                }
                if (!last && resp.code in BLOCKED) {
                    DebugLog.w("Route", "$host ответил ${resp.code} (${if (a == ProxyRouter.DIRECT) "напрямую" else "через прокси $a"}) — пробую другой путь")
                    resp.close()
                    lastErr = IOException("HTTP ${resp.code}")
                    if (a == ProxyRouter.DIRECT) router.directFailed(host)
                    continue
                }
                router.success(host, a)
                return resp
            } catch (e: IOException) {
                if (chain.call().isCanceled()) throw e
                lastErr = e
                if (a == ProxyRouter.DIRECT) router.directFailed(host)
                DebugLog.w("Route", "$host: ${if (a == ProxyRouter.DIRECT) "напрямую" else "через прокси $a"} не вышло (${e.javaClass.simpleName}: ${e.message?.take(80)})")
            }
        }
        throw lastErr ?: IOException("нет маршрута")
    }

    private companion object {
        val BLOCKED = setOf(403, 451)
    }
}
