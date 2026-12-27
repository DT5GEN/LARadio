package app.smradio.xray

import app.smradio.xray.LinkError.Why
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Share links of the V2Ray family (vless://, vmess://, trojan://, ss://) -> an Xray outbound.
 * Everything here is pure parsing in plain Kotlin (tested on the JVM); the core itself is started by [XrayCore].
 */
object XrayLinks {
    class Link(val name: String, val outbound: JsonObject, val label: String, val target: String)
    class Extracted(val links: List<String>, val unsupported: List<String>)

    private val CORE = setOf("vless", "vmess", "trojan", "ss")

    fun isLink(s: String): Boolean = s.trim().substringBefore("://", "").lowercase() in CORE

    private val TOKEN = Regex("""(?i)\b(vless|vmess|trojan|ss|socks5h|socks5|socks|http|https)://[^\s"'<>]+""")
    private val OTHER = Regex("""(?i)\b(hysteria2|hysteria|hy2|tuic|wireguard|ssr|anytls|naive\+https)://[^\s"'<>]+""")

    /** Finds all links in pasted text; a base64 subscription body is decoded first. */
    fun extract(text: String): Extracted {
        var t = text
        if (!TOKEN.containsMatchIn(t) && !OTHER.containsMatchIn(t)) {
            val d = try { b64(t.trim()) } catch (_: Throwable) { "" }
            if (d.isNotEmpty()) t = d
        }
        // plain proxies must name a port, otherwise any web link in the pasted text would become a "proxy"
        val withPort = Regex("""^[a-z0-9]+://([^/@]*@)?(\[[^\]]+\]|[^/:@]+):\d+""", RegexOption.IGNORE_CASE)
        val links = TOKEN.findAll(t).map { it.value.trimEnd(',', ';', ')', '.') }
            .filter { isLink(it) || withPort.containsMatchIn(it) }.toList()
        val other = OTHER.findAll(t).map { it.groupValues[1].lowercase() }.toList()
        val unsupported = other.groupingBy { it }.eachCount().map { "${it.key} ×${it.value}" }
        return Extracted(links, unsupported)
    }

    private const val NO_TLS = "no TLS"

    fun parse(link: String): Link = when (link.trim().substringBefore("://").lowercase()) {
        "vless" -> vless(link)
        "vmess" -> vmess(link)
        "trojan" -> trojan(link)
        "ss" -> ss(link)
        else -> fail(Why.PROTOCOL, "протокол не поддерживается")
    }

    /** "VLESS · reality · tcp"; [noTls]: how the interface calls a link without it */
    fun label(link: String, noTls: String = NO_TLS): String = try { parse(link).label.replace(NO_TLS, noTls) } catch (_: Throwable) { "?" }
    fun target(link: String): String = try { parse(link).target } catch (_: Throwable) { "" }

    // ---- helpers

    /**
     * %XX escapes as UTF-8, like android.net.Uri.decode: "+" stays "+", a broken escape is kept as it is.
     */
    internal fun percentDecode(s: String): String {
        if ('%' !in s) return s
        val out = java.io.ByteArrayOutputStream(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            val hi = if (c == '%' && i + 2 < s.length) Character.digit(s[i + 1], 16) else -1
            val lo = if (hi >= 0) Character.digit(s[i + 2], 16) else -1
            if (lo >= 0) {
                out.write(hi * 16 + lo); i += 3
            } else {
                // a whole character, so a surrogate pair is not cut in two
                val end = if (c.isHighSurrogate() && i + 1 < s.length) i + 2 else i + 1
                out.write(s.substring(i, end).toByteArray(Charsets.UTF_8)); i = end
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun fail(why: Why, log: String, about: String = ""): Nothing = throw LinkError(why, log, about)

    private fun b64(s: String): String {
        val clean = s.trim().replace('-', '+').replace('_', '/').replace(Regex("\\s"), "").trimEnd('=')
        val padded = clean + "=".repeat((4 - clean.length % 4) % 4)
        return String(java.util.Base64.getDecoder().decode(padded), Charsets.UTF_8)
    }

    private class Parts(val user: String?, val host: String, val port: Int, val q: Map<String, String>, val frag: String)

    private fun hostPort(hp: String): Pair<String, Int> {
        if (hp.startsWith("[")) {
            val end = hp.indexOf(']')
            if (end < 0) fail(Why.BAD_ADDRESS, "неверный адрес")
            return hp.substring(1, end) to (hp.substringAfter("]:", "").toIntOrNull() ?: 0)
        }
        return if (':' in hp) hp.substringBeforeLast(':') to (hp.substringAfterLast(':').toIntOrNull() ?: 0) else hp to 0
    }

    private fun split(link: String): Parts {
        var rest = link.trim().substringAfter("://")
        val frag = if ('#' in rest) percentDecode(rest.substringAfter('#')) else ""
        rest = rest.substringBefore('#')
        val query = if ('?' in rest) rest.substringAfter('?') else ""
        rest = rest.substringBefore('?')
        val auth = rest.substringBefore('/')
        val user = if ('@' in auth) auth.substringBeforeLast('@') else null
        val (host, port) = hostPort(auth.substringAfterLast('@'))
        if (host.isBlank()) fail(Why.NO_HOST, "нет адреса сервера")
        if (port !in 1..65535) fail(Why.PORT, "неверный порт")
        val q = HashMap<String, String>()
        for (kv in query.split('&')) {
            if (kv.isEmpty()) continue
            q[kv.substringBefore('=').lowercase()] = percentDecode(kv.substringAfter('=', ""))
        }
        return Parts(user?.let { percentDecode(it) }, host, port, q, frag)
    }

    /** transport + security options shared by all protocols */
    private class Opt(
        val net: String = "tcp", val header: String = "", val host: String = "", val path: String = "",
        val sec: String = "none", val sni: String = "", val fp: String = "", val alpn: String = "",
        val pbk: String = "", val sid: String = "", val spx: String = "", val service: String = "",
        val mode: String = "", val insecure: Boolean = false, val authority: String = "", val extra: String = "",
        val seed: String = "",
    )

    private fun truthy(s: String?) = s == "1" || s.equals("true", true)

    private fun optFrom(q: Map<String, String>, defaultSec: String) = Opt(
        net = (q["type"] ?: "tcp").lowercase(), header = q["headertype"] ?: "", host = q["host"] ?: "", path = q["path"] ?: "",
        sec = (q["security"] ?: defaultSec).lowercase(), sni = q["sni"] ?: q["peer"] ?: "", fp = q["fp"] ?: "", alpn = q["alpn"] ?: "",
        pbk = q["pbk"] ?: "", sid = q["sid"] ?: "", spx = q["spx"] ?: "", service = q["servicename"] ?: "", mode = q["mode"] ?: "",
        insecure = truthy(q["allowinsecure"]) || truthy(q["insecure"]), authority = q["authority"] ?: "", extra = q["extra"] ?: "",
        seed = q["seed"] ?: "",
    )

    private fun stream(o: Opt): JsonObject {
        val net = when (o.net) {
            "tcp", "raw", "" -> "tcp"
            "h2", "http" -> "h2"
            "splithttp", "xhttp" -> "xhttp"
            "mkcp", "kcp" -> "kcp"
            "ws", "grpc", "httpupgrade" -> o.net
            else -> fail(Why.TRANSPORT, "транспорт «${o.net}» не поддерживается", o.net)
        }
        val sec = when (o.sec) {
            "", "none" -> "none"
            "tls", "reality" -> o.sec
            "xtls" -> "tls"
            else -> fail(Why.SECURITY, "защита «${o.sec}» не поддерживается", o.sec)
        }
        return buildJsonObject {
            put("network", net)
            put("security", sec)
            when (net) {
                "tcp" -> if (o.header == "http") putJsonObject("tcpSettings") {
                    putJsonObject("header") {
                        put("type", "http")
                        putJsonObject("request") {
                            putJsonArray("path") { add(JsonPrimitive(o.path.ifEmpty { "/" })) }
                            putJsonObject("headers") {
                                if (o.host.isNotEmpty()) putJsonArray("Host") { o.host.split(',').forEach { add(JsonPrimitive(it.trim())) } }
                            }
                        }
                    }
                }
                "ws" -> putJsonObject("wsSettings") {
                    put("path", o.path.ifEmpty { "/" })
                    if (o.host.isNotEmpty()) putJsonObject("headers") { put("Host", o.host) }
                }
                "grpc" -> putJsonObject("grpcSettings") {
                    put("serviceName", o.service.ifEmpty { o.path })
                    put("multiMode", o.mode == "multi")
                    if (o.authority.isNotEmpty()) put("authority", o.authority)
                }
                "httpupgrade" -> putJsonObject("httpupgradeSettings") {
                    put("path", o.path.ifEmpty { "/" })
                    if (o.host.isNotEmpty()) put("host", o.host)
                }
                "xhttp" -> putJsonObject("xhttpSettings") {
                    put("path", o.path.ifEmpty { "/" })
                    if (o.host.isNotEmpty()) put("host", o.host)
                    if (o.mode.isNotEmpty()) put("mode", o.mode)
                    if (o.extra.isNotEmpty()) {
                        try { put("extra", Json.parseToJsonElement(o.extra)) } catch (_: Throwable) { }
                    }
                }
                "h2" -> putJsonObject("httpSettings") {
                    put("path", o.path.ifEmpty { "/" })
                    if (o.host.isNotEmpty()) putJsonArray("host") { o.host.split(',').forEach { add(JsonPrimitive(it.trim())) } }
                }
                "kcp" -> putJsonObject("kcpSettings") {
                    putJsonObject("header") { put("type", o.header.ifEmpty { "none" }) }
                    if (o.seed.isNotEmpty()) put("seed", o.seed)
                }
            }
            if (sec == "tls") putJsonObject("tlsSettings") {
                val sni = o.sni.ifEmpty { o.host }
                if (sni.isNotEmpty()) put("serverName", sni)
                if (o.fp.isNotEmpty()) put("fingerprint", o.fp)
                if (o.alpn.isNotEmpty()) putJsonArray("alpn") { o.alpn.split(',').forEach { add(JsonPrimitive(it.trim())) } }
                if (o.insecure) put("allowInsecure", true)
            }
            if (sec == "reality") putJsonObject("realitySettings") {
                val sni = o.sni.ifEmpty { o.host }
                if (sni.isNotEmpty()) put("serverName", sni)
                put("fingerprint", o.fp.ifEmpty { "chrome" })
                put("publicKey", o.pbk)
                put("shortId", o.sid)
                if (o.spx.isNotEmpty()) put("spiderX", o.spx)
                if (o.pbk.isEmpty()) fail(Why.REALITY_KEY, "в ссылке REALITY нет публичного ключа (pbk)")
            }
        }
    }

    private fun describe(proto: String, o: Opt) =
        proto.uppercase() + " · " + (if (o.sec == "none" || o.sec.isEmpty()) NO_TLS else o.sec) + " · " + o.net.ifEmpty { "tcp" }

    // ---- protocols

    private fun vless(link: String): Link {
        val p = split(link)
        val id = p.user?.takeIf { it.isNotBlank() } ?: fail(Why.UUID, "нет UUID")
        val o = optFrom(p.q, "none")
        val ob = buildJsonObject {
            put("protocol", "vless")
            putJsonObject("settings") {
                putJsonArray("vnext") {
                    add(buildJsonObject {
                        put("address", p.host); put("port", p.port)
                        putJsonArray("users") {
                            add(buildJsonObject {
                                put("id", id)
                                put("encryption", p.q["encryption"]?.ifEmpty { null } ?: "none")
                                p.q["flow"]?.takeIf { it.isNotEmpty() }?.let { put("flow", it) }
                            })
                        }
                    })
                }
            }
            put("streamSettings", stream(o))
        }
        return Link(p.frag.ifEmpty { "vless ${p.host}" }, ob, describe("vless", o), "${p.host}:${p.port}")
    }

    private fun trojan(link: String): Link {
        val p = split(link)
        val pass = p.user?.takeIf { it.isNotEmpty() } ?: fail(Why.PASSWORD, "нет пароля")
        val o = optFrom(p.q, "tls")
        val ob = buildJsonObject {
            put("protocol", "trojan")
            putJsonObject("settings") {
                putJsonArray("servers") {
                    add(buildJsonObject { put("address", p.host); put("port", p.port); put("password", pass) })
                }
            }
            put("streamSettings", stream(o))
        }
        return Link(p.frag.ifEmpty { "trojan ${p.host}" }, ob, describe("trojan", o), "${p.host}:${p.port}")
    }

    private fun vmess(link: String): Link {
        val raw = link.trim().substringAfter("://").substringBefore('#')
        val j: JsonObject = try {
            Json.parseToJsonElement(b64(raw)).jsonObject
        } catch (_: Throwable) {
            fail(Why.VMESS, "vmess: не читается (ожидается base64 с JSON)")
        }
        fun s(k: String) = j[k]?.jsonPrimitive?.contentOrNull ?: ""
        val host = s("add"); val port = s("port").toIntOrNull() ?: 0
        if (host.isBlank()) fail(Why.NO_HOST, "нет адреса сервера")
        if (port !in 1..65535) fail(Why.PORT, "неверный порт")
        val id = s("id").ifEmpty { fail(Why.UUID, "нет UUID") }
        val o = Opt(
            net = s("net").ifEmpty { "tcp" }.lowercase(), header = s("type"), host = s("host"), path = s("path"),
            sec = s("tls").ifEmpty { "none" }.lowercase(), sni = s("sni"), fp = s("fp"), alpn = s("alpn"),
            insecure = truthy(s("allowInsecure")), service = s("path"), mode = if (s("type") == "multi") "multi" else "",
            authority = s("authority"),
        )
        val ob = buildJsonObject {
            put("protocol", "vmess")
            putJsonObject("settings") {
                putJsonArray("vnext") {
                    add(buildJsonObject {
                        put("address", host); put("port", port)
                        putJsonArray("users") {
                            add(buildJsonObject {
                                put("id", id)
                                put("alterId", s("aid").toIntOrNull() ?: 0)
                                put("security", s("scy").ifEmpty { "auto" })
                            })
                        }
                    })
                }
            }
            put("streamSettings", stream(o))
        }
        val frag = percentDecode(link.substringAfter('#', ""))
        return Link(s("ps").ifEmpty { frag }.ifEmpty { "vmess $host" }, ob, describe("vmess", o), "$host:$port")
    }

    private fun ss(link: String): Link {
        var body = link.trim().substringAfter("://")
        val frag = if ('#' in body) percentDecode(body.substringAfter('#')) else ""
        body = body.substringBefore('#')
        val query = if ('?' in body) body.substringAfter('?') else ""
        body = body.substringBefore('?').trimEnd('/')
        val q = query.split('&').filter { it.isNotEmpty() }.associate { it.substringBefore('=').lowercase() to percentDecode(it.substringAfter('=', "")) }
        q["plugin"]?.takeIf { it.isNotBlank() }?.let { fail(Why.PLUGIN, "плагин Shadowsocks «${it.substringBefore(';')}» не поддерживается", it.substringBefore(';')) }

        val cred: String
        val hp: String
        if ('@' in body) {
            val ui = percentDecode(body.substringBeforeLast('@'))
            cred = if (':' in ui) ui else try { b64(ui) } catch (_: Throwable) { fail(Why.LOGIN, "ss: не читается логин (${ui.take(6)}…)", ui.take(6)) }
            hp = body.substringAfterLast('@')
        } else {
            val d = try { b64(body) } catch (_: Throwable) { fail(Why.BASE64, "ss: не читается base64") }
            if ('@' !in d) fail(Why.NO_HOST, "ss: нет адреса сервера")
            cred = d.substringBeforeLast('@')
            hp = d.substringAfterLast('@')
        }
        if (':' !in cred) fail(Why.METHOD, "ss: нет метода шифрования или пароля")
        val method = cred.substringBefore(':').lowercase()
        val pass = cred.substringAfter(':')
        val (host, port) = hostPort(hp)
        if (host.isBlank()) fail(Why.NO_HOST, "нет адреса сервера")
        if (port !in 1..65535) fail(Why.PORT, "неверный порт")
        val ob = buildJsonObject {
            put("protocol", "shadowsocks")
            putJsonObject("settings") {
                putJsonArray("servers") {
                    add(buildJsonObject { put("address", host); put("port", port); put("method", method); put("password", pass) })
                }
            }
        }
        return Link(frag.ifEmpty { "ss $host" }, ob, "SHADOWSOCKS · $method", "$host:$port")
    }
}
