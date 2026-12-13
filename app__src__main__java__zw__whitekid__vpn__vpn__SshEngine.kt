package zw.whitekid.vpn.vpn

import com.jcraft.jsch.ChannelDirectTCPIP
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.SocketFactory
import zw.whitekid.vpn.data.Profile
import zw.whitekid.vpn.data.Proto
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.concurrent.thread

/**
 * SSH tunnel: opens an SSH session (optionally wrapped in TLS with a custom SNI) and exposes a
 * local SOCKS5 proxy (TCP CONNECT) that forwards through SSH direct-tcpip channels.
 */
class SshEngine(private val p: Profile, private val protect: (Socket) -> Boolean) {
    companion object {
        /** the engine that is running now (the link check asks it for a cheap end-to-end probe) */
        @Volatile var current: SshEngine? = null
        /** WhatsApp's own front door: if the server can reach this, SlowDNS is doing its job */
        private val PROBE_TARGETS = listOf("g.whatsapp.net" to 443, "api.whatsapp.net" to 443)
    }

    private var session: Session? = null
    private var server: ServerSocket? = null
    @Volatile private var running = false
    @Volatile private var stopped = false

    /** true while the SSH session is up (the watchdog reconnects when this turns false) */
    fun isAlive(): Boolean = running && session?.isConnected == true

    /**
     * Cheap end-to-end link test for DNS tunnels: opens one SSH channel to WhatsApp and closes it again (a few packets,
     * no TLS, no HTTP). Returns the round trip in ms or throws. A full HTTP request through a DNS tunnel is slow and gets
     * cut off while the tunnel is busy, which made the old link check report failures although WhatsApp worked.
     */
    fun probe(timeoutMs: Int): Int {
        val s = session?.takeIf { running && it.isConnected } ?: error("SSH session is down")
        var last: Exception? = null
        for ((h, pt) in PROBE_TARGETS) {
            val t0 = System.currentTimeMillis()
            var ch: ChannelDirectTCPIP? = null
            try {
                ch = s.openChannel("direct-tcpip") as ChannelDirectTCPIP
                ch.setHost(h); ch.setPort(pt)
                ch.connect(timeoutMs)
                return (System.currentTimeMillis() - t0).toInt()
            } catch (e: Exception) { last = e }
            finally { runCatching { ch?.disconnect() } }
        }
        throw IllegalStateException(last?.message ?: "no reply")
    }

    /**
     * SSL/SNI servers usually sit behind a self-signed or unrelated certificate, so the TLS wrapper accepts any
     * certificate. It only disguises the connection; SSH itself still encrypts everything inside it.
     */
    private val trustAllFactory: SSLSocketFactory by lazy {
        val tm = object : javax.net.ssl.X509TrustManager {
            override fun checkClientTrusted(c: Array<java.security.cert.X509Certificate>?, a: String?) {}
            override fun checkServerTrusted(c: Array<java.security.cert.X509Certificate>?, a: String?) {}
            override fun getAcceptedIssuers(): Array<java.security.cert.X509Certificate> = arrayOf()
        }
        SSLContext.getInstance("TLS").apply { init(null, arrayOf<javax.net.ssl.TrustManager>(tm), java.security.SecureRandom()) }.socketFactory
    }

    private inner class Factory : SocketFactory {
        override fun createSocket(host: String, port: Int): Socket {
            val raw = Socket()
            protect(raw)                                   // keep the SSH socket outside the VPN
            if (p.proxy.isNotBlank()) {
                val ph = p.proxy.substringBeforeLast(":")
                val pp = p.proxy.substringAfterLast(":").toIntOrNull() ?: 8080
                raw.connect(InetSocketAddress(DnsResolve.resolve(ph) ?: ph, pp), 15000)
                val out = raw.getOutputStream(); val inp = raw.getInputStream()
                out.write("CONNECT $host:$port HTTP/1.1\r\nHost: ${p.hostHeader.ifBlank { "$host:$port" }}\r\n\r\n".toByteArray())
                out.flush()
                val sb = StringBuilder()
                while (!sb.endsWith("\r\n\r\n")) {
                    val b = inp.read(); if (b < 0) error("HTTP proxy closed the connection")
                    sb.append(b.toChar()); if (sb.length > 8192) error("HTTP proxy reply too long")
                }
                val status = sb.lineSequence().first()
                if (status.split(" ").getOrNull(1) != "200") error("HTTP proxy refused: $status")
            } else {
                raw.connect(InetSocketAddress(DnsResolve.resolve(host) ?: host, port), 15000)
            }
            if (p.sni.isBlank()) return raw
            val ssl = trustAllFactory.createSocket(raw, p.sni, port, true) as SSLSocket
            ssl.sslParameters = ssl.sslParameters.apply { serverNames = listOf(SNIHostName(p.sni)) }
            ssl.startHandshake()
            return ssl
        }
        override fun getInputStream(s: Socket): InputStream = s.getInputStream()
        override fun getOutputStream(s: Socket): OutputStream = s.getOutputStream()
    }

    private fun widen(key: String, extra: String): String =
        ((JSch.getConfig(key) ?: "").split(",") + extra.split(",")).map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(",")

    fun start() {
        val js = JSch()
        val s = js.getSession(p.user, p.host, p.port).apply {
            setPassword(p.secret)
            setConfig("StrictHostKeyChecking", "no")
            setSocketFactory(Factory())
            // dnstt polls the resolver more and more slowly while nothing is sent (up to 10 s between polls), so the next
            // channel open waits for a poll. A tiny SSH keep-alive every 4 s keeps the poll rate high. Same 90 s dead-link limit.
            serverAliveInterval = if (p.proto == Proto.SLOWDNS) 4000 else 15000
            setServerAliveCountMax(if (p.proto == Proto.SLOWDNS) 22 else 6)
            setConfig("PreferredAuthentications", "password,keyboard-interactive")
            // older SSH / Dropbear servers (common behind SlowDNS and SSL tunnels) only speak older algorithms: keep the modern ones
            // first and append the old ones so the login never fails with "Algorithm negotiation fail"
            setConfig("kex", widen("kex", "diffie-hellman-group14-sha1,diffie-hellman-group-exchange-sha1,diffie-hellman-group1-sha1"))
            setConfig("server_host_key", widen("server_host_key", "ssh-rsa,ssh-dss"))
            setConfig("cipher.s2c", widen("cipher.s2c", "aes128-cbc,aes192-cbc,aes256-cbc,3des-cbc"))
            setConfig("cipher.c2s", widen("cipher.c2s", "aes128-cbc,aes192-cbc,aes256-cbc,3des-cbc"))
            setConfig("mac.s2c", widen("mac.s2c", "hmac-sha1,hmac-md5"))
            setConfig("mac.c2s", widen("mac.c2s", "hmac-sha1,hmac-md5"))
            if (p.proto == Proto.SLOWDNS) {            // DNS tunnels are slow, so squeeze the data
                setConfig("compression.s2c", "zlib@openssh.com,zlib,none")
                setConfig("compression.c2s", "zlib@openssh.com,zlib,none")
            }
        }
        session = s                                    // visible to stop() while connecting, so Disconnect can interrupt a slow login
        s.connect(if (p.proto == Proto.SLOWDNS) 120000 else 45000)
        if (stopped) { runCatching { s.disconnect() }; error("stopped") }
        server = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), XrayConfig.SSH_SOCKS)) }
        running = true
        current = this
        thread(name = "ssh-socks", isDaemon = true) {
            while (running) {
                val c = try { server!!.accept() } catch (_: Exception) { break }
                thread(isDaemon = true) { runCatching { handle(c) }; runCatching { c.close() } }
            }
        }
    }

    private fun handle(c: Socket) {
        val i = c.getInputStream(); val o = c.getOutputStream()
        // greeting
        if (i.read() != 5) return
        val n = i.read(); i.skip(n.toLong()); o.write(byteArrayOf(5, 0)); o.flush()
        // request
        val hdr = ByteArray(4); readFully(i, hdr)
        if (hdr[1].toInt() != 1) { o.write(byteArrayOf(5, 7, 0, 1, 0, 0, 0, 0, 0, 0)); return } // CONNECT only
        val host = when (hdr[3].toInt()) {
            1 -> ByteArray(4).also { readFully(i, it) }.joinToString(".") { (it.toInt() and 0xff).toString() }
            3 -> ByteArray(i.read()).also { readFully(i, it) }.toString(Charsets.UTF_8)
            4 -> ByteArray(16).also { readFully(i, it) }.let { InetAddress.getByAddress(it).hostAddress!! }
            else -> return
        }
        val port = (i.read() shl 8) or i.read()
        val t0 = System.currentTimeMillis()
        val ch: ChannelDirectTCPIP
        val chIn: InputStream; val chOut: OutputStream
        try {
            ch = session!!.openChannel("direct-tcpip") as ChannelDirectTCPIP
            ch.setHost(host); ch.setPort(port)
            chIn = ch.inputStream; chOut = ch.outputStream
            ch.connect(if (p.proto == Proto.SLOWDNS) 30000 else 10000)   // DNS tunnels need longer to open a channel
        } catch (e: Exception) {
            note("SSH channel to $host:$port FAILED after ${System.currentTimeMillis() - t0} ms: ${e.message ?: e.javaClass.simpleName}")
            o.write(byteArrayOf(5, 5, 0, 1, 0, 0, 0, 0, 0, 0)); o.flush()   // tell the core the connection was refused
            return
        }
        note("SSH channel to $host:$port open in ${System.currentTimeMillis() - t0} ms")
        o.write(byteArrayOf(5, 0, 0, 1, 0, 0, 0, 0, 0, 0)); o.flush()
        val down = java.util.concurrent.atomic.AtomicLong(0)
        val t = thread(isDaemon = true) { down.set(runCatching { chIn.copyTo(o) }.getOrDefault(0L)); runCatching { c.close() } }
        val up = runCatching { i.copyTo(chOut) }.getOrDefault(0L)
        runCatching { ch.disconnect() }
        t.join(500)
        // a channel that opened but never returned a single byte is what "unexpected end of stream" means: show it
        if (down.get() == 0L && up > 0 && emptyNoted++ < 30)
            zw.whitekid.vpn.data.AppLog.log("SSH channel to $host:$port closed with NO reply (sent $up B, ${System.currentTimeMillis() - t0} ms)")
    }

    @Volatile private var noted = 0
    @Volatile private var emptyNoted = 0
    /** the first 40 channel events go to the live log, so a server that refuses or stalls connections can be seen */
    private fun note(msg: String) { if (noted++ < 40) zw.whitekid.vpn.data.AppLog.log(msg) }

    private fun readFully(i: InputStream, b: ByteArray) {
        var off = 0
        while (off < b.size) { val r = i.read(b, off, b.size - off); if (r < 0) error("eof"); off += r }
    }

    fun stop() {
        stopped = true
        running = false
        if (current === this) current = null
        runCatching { server?.close() }
        runCatching { session?.disconnect() }
        server = null; session = null
    }
}
