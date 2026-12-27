package app.smradio.data

import app.smradio.xray.LinkError.Why
import app.smradio.xray.LinkError
import android.content.Context
import app.smradio.R
import app.smradio.debug.DebugLog
import app.smradio.io.writeTextAtomically
import app.smradio.text.UiText
import app.smradio.xray.XrayCore
import app.smradio.xray.XrayLinks
import app.smradio.xray.XrayLog
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.net.Authenticator
import java.net.InetSocketAddress
import java.net.PasswordAuthentication
import java.net.Proxy
import java.net.SocketTimeoutException
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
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

/** One way out: socks5://host:port, http://host:port, optionally with user:pass@. */
@Serializable
data class ProxyProfile(val name: String, val url: String)

/** mode: 0 off, 1 auto (direct first, proxy when the station cannot be reached), 2 always through the proxy. */
@Serializable
data class ProxyConfig(
    val mode: Int = 0,
    val profiles: List<ProxyProfile> = emptyList(),
    /** countries ("la" = Los Angeles) whose stations are opened ONLY through the profiles, never directly */
    val lockedRegions: List<String> = emptyList(),
)

/**
 * Hidden "administrator" feature: some stations are blocked by the user's provider (or refuse his country). With a proxy
 * configured (a local SOCKS port of a VPN client, a server of his own, the embedded core later) such a station is opened
 * directly first, and through the proxy when that fails. The decision is remembered per host for a few hours.
 */
class ProxyRouter(context: Context) : RoutingControl {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val serializer = ListSerializer(ProxyProfile.serializer())
    private val file = File(context.filesDir, "proxy.json")
    private val core = XrayCore(context.applicationContext, object : XrayLog {
        override fun i(tag: String, msg: String) = DebugLog.i(tag, msg)
        override fun w(tag: String, msg: String) = DebugLog.w(tag, msg)
        override fun e(tag: String, msg: String, t: Throwable?) = DebugLog.e(tag, msg, t)
    })

    private val _config = MutableStateFlow(load())
    override val config: StateFlow<ProxyConfig> get() = _config

    /** the plain client of the app; proxied clients are derived from it (without this interceptor) */
    @Volatile var base: OkHttpClient? = null

    /** host of a stream address -> countries that use it (built from the catalog) */
    @Volatile private var hostRegions: Map<String, Set<String>> = emptyMap()

    fun indexStations(c: Catalog) {
        val m = HashMap<String, MutableSet<String>>()
        for (st in c.stations) for (s in st.streams) {
            val h = try { URI(s.url).host?.lowercase() } catch (_: Throwable) { null } ?: continue
            m.getOrPut(h) { HashSet() }.add(st.region.lowercase())
        }
        hostRegions = m
    }

    override fun setLocked(id: String, on: Boolean) {
        val cur = _config.value.lockedRegions
        val next = if (on) (cur + id).distinct() else cur - id
        DebugLog.i("Route", "правило страны $id: ${if (on) "ТОЛЬКО через VPN" else "обычные правила"}")
        save(_config.value.copy(lockedRegions = next))
    }

    /** true when [host] belongs to a locked country (any of its countries counts), or [region] is given and locked */
    fun isLocked(host: String, region: String? = null): Boolean {
        val locked = _config.value.lockedRegions
        if (locked.isEmpty()) return false
        if (region != null && region.lowercase() in locked) return true
        return hostRegions[host.lowercase()]?.any { it in locked } == true
    }

    private class Route(val profile: Int, val until: Long)

    private val routes = ConcurrentHashMap<String, Route>()
    private val clients = ConcurrentHashMap<Int, Pair<String, OkHttpClient>>()
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "proxy-call").apply { isDaemon = true } }

    /** profile that worked last, and profiles that failed lately (tried last) */
    @Volatile private var lastGood = -1
    private val profBad = ConcurrentHashMap<Int, Long>()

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
        profBad.clear()
        lastGood = -1
        // the embedded core is only kept alive while it can be needed
        if ((c.mode == 0 && c.lockedRegions.isEmpty()) || c.profiles.none { XrayLinks.isLink(it.url) }) {
            Thread({ core.stop() }, "xray-stop").apply { isDaemon = true }.start()
        }
        try { file.writeTextAtomically(json.encodeToString(ProxyConfig.serializer(), c)) } catch (t: Throwable) { DebugLog.w("Route", "настройки не сохранились: ${t.message}") }
    }

    override fun setMode(m: Int) {
        DebugLog.i("Route", "режим прокси: ${listOf("выкл", "авто", "всегда")[m.coerceIn(0, 2)]}")
        save(_config.value.copy(mode = m.coerceIn(0, 2)))
    }

    class ImportReport(val found: Int, val added: Int, val duplicates: Int, val failed: List<UiText>, val unsupported: List<String>) {
        /** The report shown on the routing screen; the failed links are listed under it (at most 5). */
        fun text(): UiText {
            if (found == 0 && unsupported.isEmpty()) return UiText.res(R.string.proxy_import_none)
            val head = listOfNotNull(
                if (added > 0) UiText.res(R.string.proxy_import_added, added) else UiText.res(R.string.proxy_import_nothing),
                if (duplicates > 0) UiText.res(R.string.proxy_import_duplicates, duplicates) else null,
                if (failed.isNotEmpty()) UiText.res(R.string.proxy_import_failed, failed.size) else null,
            )
            val lines = listOfNotNull(
                UiText.Join(head, " · "),
                if (unsupported.isNotEmpty()) UiText.res(R.string.proxy_import_unsupported, unsupported.joinToString(", ")) else null,
            ) + failed.take(5).map { UiText.Join(listOf(UiText.Raw("•"), it)) }
            return UiText.Join(lines, "\n")
        }
    }

    /** Many links at once (lines of a V2Ray client export or a base64 subscription). [name] is used only for a single link. */
    override fun importText(text: String, name: String): ImportReport {
        val x = XrayLinks.extract(text)
        val profiles = _config.value.profiles.toMutableList()
        var added = 0
        var dup = 0
        val failed = ArrayList<UiText>()
        for (l in x.links.distinct()) {
            if (profiles.any { it.url == l }) { dup++; continue }
            try {
                val n = if (XrayLinks.isLink(l)) {
                    XrayLinks.parse(l).let { if (x.links.size == 1 && name.isNotBlank()) name.trim() else it.name }
                } else {
                    val p = parse(l) ?: throw UserError(UiText.res(R.string.proxy_error_address_short), "не разобрать адрес")
                    if (x.links.size == 1 && name.isNotBlank()) name.trim() else "${p.host}:${p.port}"
                }
                profiles += ProxyProfile(n, l)
                added++
            } catch (e: Throwable) {
                val link = "${l.substringBefore("://")}://…${l.takeLast(12)}:"
                DebugLog.w("Route", "импорт: $link ${e.message}")
                failed += UiText.Join(listOf(UiText.Raw(link), e.said()))
            }
        }
        if (added > 0) save(_config.value.copy(profiles = profiles))
        DebugLog.i("Route", "импорт: найдено ${x.links.size}, добавлено $added, дубликатов $dup, ошибок ${failed.size}, не поддерживается ${x.unsupported}")
        return ImportReport(x.links.size, added, dup, failed, x.unsupported)
    }

    override fun remove(index: Int) {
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
        return "Прокси: режим $mode, профилей ${c.profiles.size}, хостов через прокси $via, стран под замком ${c.lockedRegions.size}"
    }

    fun parse(url: String): Parsed? {
        if (XrayLinks.isLink(url)) return Parsed(Proxy.Type.SOCKS, "127.0.0.1", core.portOf(url.trim()) ?: 0, null, null)
        return parsePlain(url)
    }

    private fun parsePlain(url: String): Parsed? = try {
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
    fun attempts(host: String, locked: Boolean = false): List<Int> {
        val c = _config.value
        val now = System.currentTimeMillis()
        val all = c.profiles.indices.sortedBy {
            when {
                it == lastGood -> 0
                (profBad[it] ?: 0L) > now - 10 * 60_000L -> 2
                else -> 1
            }
        }
        if (c.mode == 2 || locked) return all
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
        lastGood = attempt
        profBad.remove(attempt)
        val prev = routes[host]
        routes[host] = Route(attempt, System.currentTimeMillis() + 6 * 3_600_000L)
        if (prev == null || prev.profile != attempt) {
            DebugLog.i("Route", "$host открыт через прокси «${_config.value.profiles.getOrNull(attempt)?.name}»")
        }
    }

    fun profileFailed(i: Int) {
        profBad[i] = System.currentTimeMillis()
        if (lastGood == i) lastGood = -1
    }

    private fun directClient(): OkHttpClient {
        clients[DIRECT]?.let { return it.second }
        val b = base ?: throw UserError(UiText.res(R.string.proxy_error_not_ready), "клиент ещё не готов")
        val builder = b.newBuilder()
        builder.interceptors().clear()
        builder.proxy(Proxy.NO_PROXY)
        builder.connectTimeout(4, TimeUnit.SECONDS)
        val c = builder.build()
        clients[DIRECT] = "direct" to c
        return c
    }

    /** how many VPN profiles there are (AI services may go through them) */
    val profileCount: Int get() = _config.value.profiles.size

    /** The client that goes out through profile [i] (starts the core for share links). Blocking. */
    fun clientThrough(i: Int): OkHttpClient = clientFor(i)

    private fun clientFor(i: Int): OkHttpClient {
        if (i == DIRECT) return directClient()
        val p = _config.value.profiles.getOrNull(i) ?: throw UserError(UiText.res(R.string.proxy_error_no_profile), "нет такого профиля")
        if (XrayLinks.isLink(p.url)) {
            core.ensure(_config.value.profiles.map { it.url.trim() }.filter { XrayLinks.isLink(it) }.distinct())
            core.errorOf(p.url.trim())?.let { throw UserError(UiText.res(R.string.proxy_error_core, it.said()), "ядро: ${it.log}") }
            if (core.portOf(p.url.trim()) == null) throw UserError(UiText.res(R.string.proxy_error_core_stopped), "ядро не запущено")
        }
        val x = parse(p.url) ?: throw UserError(UiText.res(R.string.proxy_error_address_short), "не разобрать адрес прокси")
        val key = p.url + "|" + x.port
        clients[i]?.let { if (it.first == key) return it.second }
        val b = base ?: throw UserError(UiText.res(R.string.proxy_error_not_ready), "клиент ещё не готов")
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
        clients[i] = key to c
        return c
    }

    /**
     * Runs [req] through profile [i] ([DIRECT] = no proxy); cancelled together with [parent]. With [deadlineMs] > 0 the
     * attempt is given up when the response headers have not arrived by then (slow DNS, throttled or silent server) —
     * the caller then tries the next way out instead of waiting for the player's own timeout.
     */
    fun execute(i: Int, req: Request, parent: Call, deadlineMs: Long = 0): Response {
        val client = clientFor(i)
        val inner = client.newCall(req)
        val f = pool.submit<Response> { inner.execute() }
        val end = if (deadlineMs > 0) System.currentTimeMillis() + deadlineMs else Long.MAX_VALUE
        fun abandon() {
            inner.cancel()
            pool.execute { try { f.get().close() } catch (_: Throwable) { } }
        }
        while (true) {
            if (parent.isCanceled()) { abandon(); throw IOException("Canceled") }
            val left = end - System.currentTimeMillis()
            if (left <= 0) { abandon(); throw SocketTimeoutException("нет ответа за $deadlineMs мс") }
            try {
                return f.get(minOf(250L, left), TimeUnit.MILLISECONDS)
            } catch (_: TimeoutException) {
            } catch (e: ExecutionException) {
                throw (e.cause as? IOException) ?: IOException(e.cause)
            } catch (e: InterruptedException) {
                abandon(); throw InterruptedIOException()
            }
        }
    }

    /** For the admin screen: opens a test page through the profile; returns a one-line verdict. Blocking. */
    override fun test(i: Int): UiText {
        val client = try { clientFor(i) } catch (e: Throwable) { return UiText.Join(listOf(UiText.Raw("✗"), e.said())) }
        val t0 = System.currentTimeMillis()
        return try {
            val ok = client.newCall(Request.Builder().url("https://www.gstatic.com/generate_204").build()).execute().use { it.code in 200..299 }
            val ms = System.currentTimeMillis() - t0
            if (!ok) return UiText.res(R.string.proxy_test_bad_answer, ms)
            val where = try {
                client.newCall(Request.Builder().url("http://ip-api.com/line/?fields=countryCode,query").build()).execute().use { r ->
                    r.body?.string()?.trim()?.lines()?.joinToString(" · ")
                }
            } catch (_: Throwable) { null }
            if (where == null) UiText.res(R.string.proxy_test_ok, ms) else UiText.res(R.string.proxy_test_ok_exit, ms, where)
        } catch (e: Throwable) {
            if (e is UserError) UiText.Join(listOf(UiText.Raw("✗"), e.text)) else UiText.Raw("✗ ${e.javaClass.simpleName}: ${e.message?.take(120)}")
        }
    }

    companion object {
        const val DIRECT = -1
        /** set by callers that know the country of a request (the station list sync); removed by the interceptor */
        const val REGION_HEADER = "X-SM-Region"
    }
}

/** Application-level interceptor: tries the ways out in the order the router suggests. */
class ProxyFallbackInterceptor(private val router: ProxyRouter) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        var req = chain.request()
        val host = req.url.host
        val region = req.header(ProxyRouter.REGION_HEADER)
        if (region != null) req = req.newBuilder().removeHeader(ProxyRouter.REGION_HEADER).build()
        if (router.bypass(host)) return chain.proceed(req)
        // a locked country never goes direct: not even a first try, and no way back to direct when the profiles fail
        val locked = router.isLocked(host, region)
        if (!locked && !router.active()) return chain.proceed(req)
        val attempts = router.attempts(host, locked)
        if (attempts.isEmpty()) {
            DebugLog.w("Route", "$host: страна под замком, профилей VPN нет — напрямую не открываю")
            throw UserError(UiText.res(R.string.proxy_error_locked), "страна под замком: нет профилей VPN")
        }
        var lastErr: IOException? = null
        for ((n, a) in attempts.withIndex()) {
            val last = n == attempts.lastIndex
            if (chain.call().isCanceled()) throw IOException("Canceled")
            try {
                // while another way out exists an attempt gets a deadline for the response headers, so a blocked or
                // throttled host does not hold the player until its own startup timeout
                val resp = if (a == ProxyRouter.DIRECT && last) {
                    chain.proceed(req)
                } else {
                    router.execute(a, req, chain.call(), if (last) 0L else if (a == ProxyRouter.DIRECT) 6000L else 9000L)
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
                if (a == ProxyRouter.DIRECT) router.directFailed(host) else router.profileFailed(a)
                DebugLog.w("Route", "$host: ${if (a == ProxyRouter.DIRECT) "напрямую" else "через прокси $a"} не вышло (${e.javaClass.simpleName}: ${e.message?.take(80)})")
            }
        }
        throw lastErr ?: UserError(UiText.res(R.string.proxy_error_no_route), "нет маршрута")
    }

    private companion object {
        val BLOCKED = setOf(403, 451)
    }
}

/** What the routing screen says of a failure. */
internal fun Throwable.said(): UiText = when (this) {
    is LinkError -> when (why) {
        Why.PROTOCOL -> UiText.res(R.string.proxy_error_protocol)
        Why.BAD_ADDRESS -> UiText.res(R.string.proxy_error_bad_address)
        Why.NO_HOST -> UiText.res(R.string.proxy_error_no_host)
        Why.PORT -> UiText.res(R.string.proxy_error_port)
        Why.TRANSPORT -> UiText.res(R.string.proxy_error_transport, about)
        Why.SECURITY -> UiText.res(R.string.proxy_error_security, about)
        Why.REALITY_KEY -> UiText.res(R.string.proxy_error_reality)
        Why.UUID -> UiText.res(R.string.proxy_error_uuid)
        Why.PASSWORD -> UiText.res(R.string.proxy_error_password)
        Why.VMESS -> UiText.res(R.string.proxy_error_vmess)
        Why.PLUGIN -> UiText.res(R.string.proxy_error_plugin, about)
        Why.LOGIN -> UiText.res(R.string.proxy_error_login, about)
        Why.BASE64 -> UiText.res(R.string.proxy_error_base64)
        Why.METHOD -> UiText.res(R.string.proxy_error_method)
        Why.CORE_MISSING -> UiText.res(R.string.proxy_error_core_missing)
        Why.CORE_CONFIG -> UiText.res(R.string.proxy_error_core_config)
        Why.CORE_SAID -> UiText.Raw(about)
    }
    else -> userText(UiText.Raw(javaClass.simpleName))
}
