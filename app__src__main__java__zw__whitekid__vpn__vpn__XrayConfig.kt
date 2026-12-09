package zw.whitekid.vpn.vpn

import org.json.JSONArray
import org.json.JSONObject
import zw.whitekid.vpn.data.Profile
import zw.whitekid.vpn.data.Store
import zw.whitekid.vpn.data.Proto

/**
 * Builds the Xray config for VLESS / VMess / Trojan / Shadowsocks / SSH / SlowDNS.
 *
 * DNS design (v3): the slow part of the old setup was that EVERY name an app looked up had to cross the tunnel as a
 * brand new TCP connection to 8.8.8.8:53 (over SSH that is a whole new SSH channel, over SlowDNS several seconds).
 * Now, in Fast DNS mode, the core answers every lookup instantly with a fake address from a private pool (FakeDNS) and
 * remembers which name it belongs to. When the app connects to that address, the core swaps the real name back in and
 * hands the NAME to the server (a VPN server or the SSH server), which resolves it on its own fast network. This is
 * what other VPN apps do: no lookup ever waits for the tunnel, and no lookup can leak to the phone's network.
 *
 * Plain mode (Fast DNS off, or the auto-heal retry) keeps classic resolvers as a safety net.
 */
object XrayConfig {
    const val SOCKS_IN = 10808   // Xray inbound the TUN bridge talks to
    const val SSH_SOCKS = 10809  // local SOCKS5 exposed by SshEngine
    private const val FAKE_POOL = "198.18.0.0/15"

    /** Set when Fast DNS failed its end-to-end self-test: the rest of this session uses plain DNS. Reset on every manual connect. */
    @Volatile var sessionPlain = false
    /** What the config built last really used (the supervisor and the DNS check read this). */
    @Volatile var lastFast = false

    /** True when this attempt uses FakeDNS. Auto-heal drops back to plain DNS from the third try on. */
    fun fastDns(heal: Int) = Store.fastDns && heal < 2 && !sessionPlain

    /** withTun adds Xray's own TUN inbound (the phone's traffic); the SOCKS inbound is always there for the self-test. */
    fun build(p: Profile, dns: List<String>, withTun: Boolean = true, mtu: Int = 1400, heal: Int = 0, blockDot: Boolean = true): String {
        val viaProxy = p.proto != Proto.SSH && p.proto != Proto.SLOWDNS
        val lean = p.proto == Proto.SLOWDNS      // a DNS tunnel carries ~100 bytes per round trip: no TLS handshakes, few resolvers
        val fake = fastDns(heal)
        lastFast = fake
        val hosts = JSONObject()
        val servers = JSONArray().apply {
            // The proxy server's own name must be looked up BEFORE the tunnel exists, directly on the real network (this app
            // is outside the VPN). It is pinned in "hosts" so the core never asks the tunnel for it.
            if (viaProxy && !DnsResolve.isIp(p.host)) {
                DnsResolve.resolve(p.host, dns)?.let { hosts.put(p.host, it) }
                put(JSONObject().put("address", "localhost").put("domains", JSONArray().put("full:${p.host}")))
            }
            if (fake) {
                put("fakedns")                    // every other name: instant fake answer, the server resolves the real one
                put("localhost")                  // only used if the fake pool ever returns nothing
            } else {
                // SlowDNS: this app sits outside the VPN, so the phone's own resolver answers instantly
                if (lean) put("localhost")
                dns.take(if (lean) 1 else dns.size).forEach { put(dnsServer(it, heal, lean)) }
                // backup chain: if the chosen resolver stalls, the next ones answer instead of the lookup hanging
                listOf("8.8.8.8", "1.1.1.1", "9.9.9.9").filter { it !in dns }.take(if (lean) 1 else 2).forEach { put("tcp://$it") }
                if (!lean) put("localhost")
            }
        }
        val outbound = if (p.proto == Proto.SSH || p.proto == Proto.SLOWDNS) sshOutbound() else proxyOutbound(p, heal)
        val over = JSONArray().put("http").put("tls").apply { if (fake) put("fakedns") }
        val sniff = JSONObject().put("enabled", true).put("destOverride", over)
        val inboundsArr = JSONArray().put(JSONObject().apply {
            put("tag", "socks-in"); put("port", SOCKS_IN); put("listen", "127.0.0.1"); put("protocol", "socks")
            put("settings", JSONObject().put("auth", "noauth").put("udp", true))
            put("sniffing", sniff)
        })
        if (withTun) inboundsArr.put(JSONObject().put("tag", "tun-in").put("protocol", "tun")
            .put("settings", JSONObject().put("name", "xray0").put("MTU", mtu).put("userLevel", 0))
            .put("sniffing", sniff))

        val rules = JSONArray()
        // only the phone's UDP DNS goes to Xray's resolver; the resolver's own TCP queries to 8.8.8.8 must NOT match
        // this rule or they loop back into it
        rules.put(JSONObject().put("type", "field").put("network", "udp").put("port", "53").put("outboundTag", "dns-out"))
        // Android's automatic "Private DNS" tries DNS-over-TLS first. Through a tunnel that either bypasses our fast DNS or
        // hangs for seconds before falling back, so it is refused at once and Android falls back to normal DNS.
        // (Skipped when the user pinned a Private DNS hostname: that setting would then have no DNS at all.)
        if (blockDot) rules.put(JSONObject().put("type", "field").put("network", "tcp").put("port", "853").put("outboundTag", "block"))
        // QUIC (UDP 443) cannot pass SSH/SlowDNS and is often slow elsewhere: refuse it so apps switch to normal HTTPS instantly
        rules.put(JSONObject().put("type", "field").put("network", "udp").put("port", "443").put("outboundTag", "block"))

        val dnsObj = JSONObject().put("servers", servers).put("hosts", hosts)
            // UseIPv4: the tunnel is IPv4 only, so AAAA lookups only double the traffic (very costly over SSH/SlowDNS)
            .put("queryStrategy", "UseIPv4")
        if (!fake && !lean) dnsObj.put("enableParallelQuery", true)   // plain mode: ask all resolvers at once, first answer wins

        return JSONObject().apply {
            put("log", JSONObject().put("loglevel", "warning"))
            put("dns", dnsObj)
            if (fake) put("fakedns", JSONArray().put(JSONObject().put("ipPool", FAKE_POOL).put("poolSize", 65535)))
            put("inbounds", inboundsArr)
            put("outbounds", JSONArray().put(outbound.put("tag", "proxy"))
                .put(JSONObject().put("tag", "direct").put("protocol", "freedom"))
                .put(JSONObject().put("tag", "block").put("protocol", "blackhole"))
                .put(JSONObject().put("tag", "dns-out").put("protocol", "dns")))
            put("routing", JSONObject().put("domainStrategy", "AsIs").put("rules", rules))
        }.toString()
    }

    private val DOH = mapOf(
        "8.8.8.8" to "https://8.8.8.8/dns-query", "8.8.4.4" to "https://8.8.4.4/dns-query",
        "1.1.1.1" to "https://1.1.1.1/dns-query", "1.0.0.1" to "https://1.0.0.1/dns-query",
        "9.9.9.9" to "https://9.9.9.9/dns-query", "149.112.112.112" to "https://149.112.112.112/dns-query")

    /** Plain DNS over TCP, or DNS-over-HTTPS when Secure DNS is on and the resolver supports it. */
    private fun dnsServer(ip: String, heal: Int, lean: Boolean = false): String = if (Store.doh && heal < 2 && !lean) (DOH[ip] ?: "tcp://$ip") else "tcp://$ip"

    private fun sshOutbound() = JSONObject().put("protocol", "socks").put("settings",
        JSONObject().put("servers", JSONArray().put(JSONObject().put("address", "127.0.0.1").put("port", SSH_SOCKS))))

    private fun proxyOutbound(p: Profile, heal: Int): JSONObject {
        val o = JSONObject()
        when (p.proto) {
            Proto.VLESS -> {
                o.put("protocol", "vless")
                o.put("settings", JSONObject().put("vnext", JSONArray().put(JSONObject()
                    .put("address", p.host).put("port", p.port)
                    .put("users", JSONArray().put(JSONObject().put("id", p.user).put("encryption", "none")
                        .apply { if (p.flow.isNotBlank()) put("flow", p.flow) })))))
            }
            Proto.VMESS -> {
                o.put("protocol", "vmess")
                o.put("settings", JSONObject().put("vnext", JSONArray().put(JSONObject()
                    .put("address", p.host).put("port", p.port)
                    .put("users", JSONArray().put(JSONObject().put("id", p.user).put("alterId", 0).put("security", "auto"))))))
            }
            Proto.TROJAN -> {
                o.put("protocol", "trojan")
                o.put("settings", JSONObject().put("servers", JSONArray().put(JSONObject()
                    .put("address", p.host).put("port", p.port).put("password", p.user))))
            }
            Proto.SHADOWSOCKS -> {
                o.put("protocol", "shadowsocks")
                o.put("settings", JSONObject().put("servers", JSONArray().put(JSONObject()
                    .put("address", p.host).put("port", p.port).put("method", p.secret).put("password", p.user))))
            }
            else -> error("not an Xray protocol")
        }
        if (p.proto != Proto.SHADOWSOCKS) o.put("streamSettings", stream(p))
        if (Store.mux && heal < 2 && (p.proto == Proto.VLESS || p.proto == Proto.VMESS || p.proto == Proto.TROJAN))
            o.put("mux", JSONObject().put("enabled", true).put("concurrency", 8))
        return o
    }

    private fun stream(p: Profile): JSONObject {
        val s = JSONObject().put("network", p.network).put("security", p.security)
        val name = p.sni.ifBlank { p.hostHeader.ifBlank { p.host } }
        when (p.security) {
            "tls" -> s.put("tlsSettings", JSONObject().put("serverName", name)
                .put("fingerprint", p.fingerprint).put("allowInsecure", p.insecure)
                .apply { if (p.alpn.isNotBlank()) put("alpn", JSONArray(p.alpn.split(","))) })
            "reality" -> s.put("realitySettings", JSONObject().put("serverName", name)
                .put("fingerprint", p.fingerprint).put("publicKey", p.publicKey).put("shortId", p.shortId))
        }
        when (p.network) {
            "ws" -> s.put("wsSettings", JSONObject().put("path", p.path.ifBlank { "/" })
                .put("headers", JSONObject().put("Host", p.hostHeader.ifBlank { name })))
            "grpc" -> s.put("grpcSettings", JSONObject().put("serviceName", p.path))
            "httpupgrade" -> s.put("httpupgradeSettings", JSONObject().put("path", p.path.ifBlank { "/" }).put("host", p.hostHeader.ifBlank { name }))
            "xhttp", "splithttp" -> {
                s.put("network", "xhttp")
                s.put("xhttpSettings", JSONObject().put("path", p.path.ifBlank { "/" }).put("host", p.hostHeader.ifBlank { name }))
            }
        }
        return s
    }
}
