package app.smradio.xray

import android.content.Context
import android.provider.Settings
import android.util.Base64
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import java.io.File
import java.security.MessageDigest

/**
 * The embedded Xray core (libv2ray from AndroidLibXrayLite) running inside the app process.
 * No VpnService: every share link becomes a SOCKS inbound on 127.0.0.1:BASE+k that is wired to its own outbound, so the
 * router can send single requests of the app through any of them while the rest of the phone is untouched.
 */
class XrayCore(private val context: Context, private val log: XrayLog) {
    private var controller: CoreController? = null
    private var signature: String? = null
    private val ports = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val errors = java.util.concurrent.ConcurrentHashMap<String, LinkError>()
    private var inited = false

    private val handler = object : CoreCallbackHandler {
        override fun onEmitStatus(p0: Long, p1: String?): Long = 0
        override fun shutdown(): Long = 0
        override fun startup(): Long = 0
    }

    // not synchronized: the router asks on every request, also while the core is being (re)started
    fun portOf(link: String): Int? = ports[link]
    fun errorOf(link: String): LinkError? = errors[link]

    @Synchronized fun running(): Boolean = try { controller?.isRunning == true } catch (_: Throwable) { false }

    /** Makes sure the core runs exactly for [links]; restarts it when the set changed. Blocking (well under a second). */
    @Synchronized fun ensure(links: List<String>) {
        val sig = links.joinToString("\n")
        if (sig == signature && running()) return
        stopLocked()
        signature = sig
        ports.clear(); errors.clear()
        if (links.isEmpty()) return
        if (!init()) {
            links.forEach { errors[it] = LinkError(LinkError.Why.CORE_MISSING, "ядро Xray не загрузилось") }
            return
        }

        // parse everything; broken links are reported per profile, not for the whole set
        val good = ArrayList<Triple<String, Int, XrayLinks.Link>>()
        links.forEachIndexed { k, l ->
            try {
                good += Triple(l, BASE_PORT + k, XrayLinks.parse(l))
            } catch (e: Throwable) {
                errors[l] = e as? LinkError ?: said(e.message ?: e.javaClass.simpleName)
            }
        }
        if (good.isEmpty()) return

        if (start(good)) {
            good.forEach { ports[it.first] = it.second }
            log.i("Core", "ядро запущено, профилей: ${good.size}")
            return
        }
        // something in the set is not accepted by the core: find out what, keep the rest working
        log.w("Core", "набор не запустился, проверяю профили по одному")
        val ok = ArrayList<Triple<String, Int, XrayLinks.Link>>()
        for (g in good) {
            if (start(listOf(g), quiet = true)) { ok += g; stopLocked() } else errors[g.first] = lastError?.let(::said) ?: LinkError(LinkError.Why.CORE_CONFIG, "ядро не приняло конфиг")
        }
        if (ok.isNotEmpty() && start(ok)) {
            ok.forEach { ports[it.first] = it.second }
            log.i("Core", "ядро запущено, профилей: ${ok.size} из ${good.size}")
        }
    }

    @Synchronized fun stop() {
        stopLocked()
        signature = null
        ports.clear()
    }

    private var lastError: String? = null
    private fun said(text: String) = LinkError(LinkError.Why.CORE_SAID, text, text)

    private fun start(items: List<Triple<String, Int, XrayLinks.Link>>, quiet: Boolean = false): Boolean {
        return try {
            val cfg = config(items).toString()
            val c = Libv2ray.newCoreController(handler)
            c.startLoop(cfg, 0)
            controller = c
            true
        } catch (e: Throwable) {
            lastError = e.message?.take(160)
            if (!quiet) log.e("Core", "не удалось запустить ядро", e)
            controller = null
            false
        }
    }

    private fun stopLocked() {
        val c = controller ?: return
        controller = null
        try { c.stopLoop() } catch (e: Throwable) { log.w("Core", "остановка ядра: ${e.message}") }
    }

    private fun init(): Boolean {
        if (inited) return true
        return try {
            val dir = File(context.filesDir, "xray").apply { mkdirs() }
            @Suppress("HardwareIds")
            val id = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "santa-monica-radio"
            val key = Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(id.toByteArray()), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
            Libv2ray.initCoreEnv(dir.absolutePath, key)
            log.i("Core", "Xray ${Libv2ray.checkVersionX()}")
            inited = true
            true
        } catch (e: Throwable) {
            log.e("Core", "ядро Xray недоступно (нет нативной библиотеки для этого процессора?)", e)
            false
        }
    }

    /**
     * Xray 26 refuses vless/trojan without TLS to a public IP ("prohibited unless the server address is a private IP or
     * domain"). The user's own servers are like that, so the IP is replaced by a made-up domain that the core's static
     * DNS table maps straight back to the same IP (and the dial is told to use the core's DNS).
     */
    private fun allowPlain(ob: JsonObject, hosts: MutableMap<String, String>): JsonObject {
        val proto = ob["protocol"]?.jsonPrimitive?.content
        if (proto != "vless" && proto != "trojan") return ob
        val stream = ob["streamSettings"]?.jsonObject ?: return ob
        if ((stream["security"]?.jsonPrimitive?.content ?: "none") != "none") return ob
        val st = ob["settings"]?.jsonObject ?: return ob
        val key = if (st.containsKey("vnext")) "vnext" else "servers"
        val first = st[key]?.jsonArray?.firstOrNull()?.jsonObject ?: return ob
        val addr = first["address"]?.jsonPrimitive?.content ?: return ob
        val isIp = ':' in addr || addr.all { it.isDigit() || it == '.' }
        if (!isIp) return ob
        val fake = "srv-" + addr.replace('.', '-').replace(':', '-') + ".xray-host"
        hosts[fake] = addr
        val newFirst = JsonObject(first + ("address" to JsonPrimitive(fake)))
        val newSt = JsonObject(st + (key to JsonArray(listOf(newFirst))))
        val sockopt = buildJsonObject { put("domainStrategy", "UseIP") }
        val newStream = JsonObject(stream + ("sockopt" to sockopt))
        return JsonObject(ob + ("settings" to newSt) + ("streamSettings" to newStream))
    }

    private fun config(items: List<Triple<String, Int, XrayLinks.Link>>): JsonObject {
        val hosts = LinkedHashMap<String, String>()
        val outs = items.map { allowPlain(it.third.outbound, hosts) }
        return buildConfig(items, outs, hosts)
    }

    private fun buildConfig(items: List<Triple<String, Int, XrayLinks.Link>>, outs: List<JsonObject>, hosts: Map<String, String>): JsonObject = buildJsonObject {
        putJsonObject("log") { put("loglevel", "warning") }
        putJsonObject("dns") {
            if (hosts.isNotEmpty()) putJsonObject("hosts") { hosts.forEach { (k, v) -> put(k, v) } }
            putJsonArray("servers") {
                add(JsonPrimitive("https+local://1.1.1.1/dns-query"))
                add(JsonPrimitive("8.8.8.8"))
                add(JsonPrimitive("1.1.1.1"))
            }
        }
        putJsonArray("inbounds") {
            items.forEachIndexed { k, (_, port, _) ->
                add(buildJsonObject {
                    put("tag", "in-$k")
                    put("listen", "127.0.0.1")
                    put("port", port)
                    put("protocol", "socks")
                    putJsonObject("settings") { put("auth", "noauth"); put("udp", false) }
                })
            }
        }
        putJsonArray("outbounds") {
            outs.forEachIndexed { k, ob ->
                add(JsonObject(ob + ("tag" to JsonPrimitive("out-$k"))))
            }
            add(buildJsonObject { put("tag", "direct"); put("protocol", "freedom") })
        }
        putJsonObject("routing") {
            put("domainStrategy", "AsIs")
            putJsonArray("rules") {
                items.forEachIndexed { k, _ ->
                    add(buildJsonObject {
                        put("type", "field")
                        putJsonArray("inboundTag") { add(JsonPrimitive("in-$k")) }
                        put("outboundTag", "out-$k")
                    })
                }
            }
        }
    }

    companion object {
        const val BASE_PORT = 20800
    }
}
