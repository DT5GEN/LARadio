package app.smradio.xray

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Base64

/** Share links turned into the core's outbound settings: plain parsing, checked on the JVM. */
class XrayLinksTest {
    private fun b64(s: String) = Base64.getEncoder().encodeToString(s.toByteArray())
    private fun JsonObject.obj(k: String) = getValue(k).jsonObject
    private fun JsonObject.str(k: String) = getValue(k).jsonPrimitive.content
    private fun server(o: JsonObject, list: String) = o.obj("settings").getValue(list).jsonArray[0].jsonObject
    private fun failsWith(link: String, part: String) {
        try { XrayLinks.parse(link); fail("parsed $link") } catch (e: IllegalArgumentException) {
            assertTrue("${e.message} has $part", e.message.orEmpty().contains(part))
        }
    }

    @Test fun `the four core schemes are links and others are not`() {
        assertTrue(XrayLinks.isLink("vless://id@h:1"))
        assertTrue(XrayLinks.isLink("  VMess://abc"))
        assertTrue(XrayLinks.isLink("trojan://p@h:1"))
        assertTrue(XrayLinks.isLink("ss://abc"))
        assertFalse(XrayLinks.isLink("socks5://h:1080"))
        assertFalse(XrayLinks.isLink("https://example.com"))
    }

    @Test fun `vless with reality keeps the user, the flow and the keys`() {
        val l = XrayLinks.parse("vless://uuid-1@example.org:443?security=reality&sni=www.site.com&pbk=KEY&sid=ab&fp=firefox&flow=xtls-rprx-vision&type=tcp#My%20Server")
        assertEquals("My Server", l.name)
        assertEquals("example.org:443", l.target)
        assertEquals("VLESS · reality · tcp", l.label)
        val vnext = server(l.outbound, "vnext")
        assertEquals("example.org", vnext.str("address"))
        assertEquals(443, vnext.getValue("port").jsonPrimitive.int)
        val user = vnext.getValue("users").jsonArray[0].jsonObject
        assertEquals("uuid-1", user.str("id"))
        assertEquals("none", user.str("encryption"))
        assertEquals("xtls-rprx-vision", user.str("flow"))
        val reality = l.outbound.obj("streamSettings").obj("realitySettings")
        assertEquals("www.site.com", reality.str("serverName"))
        assertEquals("firefox", reality.str("fingerprint"))
        assertEquals("KEY", reality.str("publicKey"))
        assertEquals("ab", reality.str("shortId"))
    }

    @Test fun `reality without a public key is refused`() {
        failsWith("vless://id@h:443?security=reality&sni=s", "pbk")
    }

    @Test fun `vless over websocket with tls takes the path, the host and the alpn`() {
        val s = XrayLinks.parse("vless://id@h.net:8443?type=ws&security=tls&path=%2Fws%3Fed%3D2048&host=cdn.net&alpn=h2,http%2F1.1").outbound.obj("streamSettings")
        assertEquals("ws", s.str("network"))
        assertEquals("/ws?ed=2048", s.obj("wsSettings").str("path"))
        assertEquals("cdn.net", s.obj("wsSettings").obj("headers").str("Host"))
        val tls = s.obj("tlsSettings")
        assertEquals("cdn.net", tls.str("serverName"))
        assertEquals(listOf("h2", "http/1.1"), tls.getValue("alpn").jsonArray.map { it.jsonPrimitive.content })
    }

    @Test fun `grpc takes the service name and the multi mode`() {
        val g = XrayLinks.parse("vless://id@h:443?type=grpc&serviceName=svc&mode=multi&security=tls").outbound.obj("streamSettings").obj("grpcSettings")
        assertEquals("svc", g.str("serviceName"))
        assertEquals("true", g.getValue("multiMode").jsonPrimitive.content)
    }

    @Test fun `an ipv6 address in brackets keeps its port`() {
        val l = XrayLinks.parse("trojan://pw@[2001:db8::1]:443#v6")
        assertEquals("2001:db8::1:443", l.target)
        assertEquals("2001:db8::1", server(l.outbound, "servers").str("address"))
    }

    @Test fun `trojan uses tls unless the link says otherwise`() {
        val l = XrayLinks.parse("trojan://p%40ss@h:443?sni=s.net")
        assertEquals("p@ss", server(l.outbound, "servers").str("password"))
        assertEquals("tls", l.outbound.obj("streamSettings").str("security"))
        assertEquals("trojan h", l.name)
    }

    @Test fun `vmess is base64 json`() {
        val json = """{"v":"2","ps":"Office","add":"vm.net","port":"8080","id":"uuid-2","aid":"0","net":"ws","path":"/v","host":"vm.net","tls":"tls"}"""
        val l = XrayLinks.parse("vmess://" + b64(json))
        assertEquals("Office", l.name)
        assertEquals("vm.net:8080", l.target)
        assertEquals("VMESS · tls · ws", l.label)
        val user = server(l.outbound, "vnext").getValue("users").jsonArray[0].jsonObject
        assertEquals("uuid-2", user.str("id"))
        assertEquals("auto", user.str("security"))
    }

    @Test fun `vmess that is not base64 json is refused`() {
        failsWith("vmess://not-json", "vmess")
    }

    @Test fun `shadowsocks in both the sip002 and the old form`() {
        val sip = XrayLinks.parse("ss://" + b64("aes-256-gcm:secret") + "@ss.net:8388#Home")
        val old = XrayLinks.parse("ss://" + b64("chacha20-ietf-poly1305:pw@old.net:443"))
        assertEquals("Home", sip.name)
        assertEquals("SHADOWSOCKS · aes-256-gcm", sip.label)
        assertEquals("secret", server(sip.outbound, "servers").str("password"))
        assertEquals("old.net:443", old.target)
        assertEquals("chacha20-ietf-poly1305", server(old.outbound, "servers").str("method"))
    }

    @Test fun `a shadowsocks plugin is refused with its name`() {
        failsWith("ss://" + b64("aes-128-gcm:pw") + "@h:1?plugin=v2ray-plugin%3Bmode%3Dws", "v2ray-plugin")
    }

    @Test fun `a bad port, a missing host and an unknown transport are refused`() {
        failsWith("vless://id@h:0", "порт")
        failsWith("vless://id@:443", "адрес")
        failsWith("vless://id@h:443?type=quic", "quic")
    }

    @Test fun `label and target never throw`() {
        assertEquals("?", XrayLinks.label("vless://broken"))
        assertEquals("", XrayLinks.target("nonsense"))
    }

    @Test fun `links are found in pasted text and plain proxies need a port`() {
        val x = XrayLinks.extract("my servers vless://a@h:1#one, trojan://p@h:2. also https://example.com and socks5://10.0.0.1:1080 hysteria2://x@y:1")
        assertEquals(listOf("vless://a@h:1#one", "trojan://p@h:2", "socks5://10.0.0.1:1080"), x.links)
        assertEquals(listOf("hysteria2 ×1"), x.unsupported)
    }

    @Test fun `a base64 subscription is decoded before looking for links`() {
        val x = XrayLinks.extract(b64("vless://a@h:1\ntrojan://p@h:2\n"))
        assertEquals(listOf("vless://a@h:1", "trojan://p@h:2"), x.links)
    }

    @Test fun `percent escapes decode as utf8 and plus stays plus`() {
        assertEquals("Москва 1", XrayLinks.percentDecode("%D0%9C%D0%BE%D1%81%D0%BA%D0%B2%D0%B0%201"))
        assertEquals("a+b", XrayLinks.percentDecode("a+b"))
        assertEquals("100%", XrayLinks.percentDecode("100%"))
        assertEquals("%zz ok", XrayLinks.percentDecode("%zz%20ok"))
    }
}
