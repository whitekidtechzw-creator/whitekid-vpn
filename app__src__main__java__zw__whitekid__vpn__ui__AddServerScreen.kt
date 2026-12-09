package zw.whitekid.vpn.ui

import android.content.ClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import zw.whitekid.vpn.data.AppLog
import zw.whitekid.vpn.data.Builtin
import zw.whitekid.vpn.data.ImportResult
import zw.whitekid.vpn.data.Importer
import zw.whitekid.vpn.data.LinkParser
import zw.whitekid.vpn.data.Profile
import zw.whitekid.vpn.vpn.Warp
import java.util.UUID

private val MODES = listOf(
    "ssl" to "SSL (SSH + SNI)", "ssh" to "SSH", "slowdns" to "SlowDNS", "vless" to "VLESS",
    "vmess" to "VMess", "trojan" to "Trojan", "ss" to "Shadowsocks", "wg" to "WireGuard"
)

@Composable
fun AddServerScreen(initial: String, onClose: () -> Unit, onAdded: (List<Profile>, String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("Add a server", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {

            // ---------------------------------------------------------------- import
            var text by remember { mutableStateOf(initial) }
            var pass by remember { mutableStateOf("") }
            var needPass by remember { mutableStateOf(false) }
            var err by remember { mutableStateOf("") }
            var busy by remember { mutableStateOf(false) }
            val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
                uri?.let { text = ctx.contentResolver.openInputStream(it)?.bufferedReader()?.readText().orEmpty(); err = "" }
            }
            Panel {
                Text("Import", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("Paste a link (vless://, vmess://, trojan://, ss://, ssh://, slowdns://), a config URL, a WireGuard config or a shared file code.",
                    color = WkMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
                OutlinedTextField(text, { text = it; err = "" }, Modifier.fillMaxWidth().heightIn(min = 110.dp, max = 220.dp),
                    placeholder = { Text("Paste here…") })
                if (needPass) OutlinedTextField(pass, { pass = it; err = "" }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true,
                    label = { Text("File password") })
                if (err.isNotEmpty()) Text(err, color = WkRed, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        val t = ctx.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                        if (t.isNotBlank()) { text = t; err = "" } else err = "The clipboard is empty."
                    }) { Text("Paste") }
                    OutlinedButton(onClick = { picker.launch("*/*") }) { Text("File") }
                    Button(enabled = !busy && text.isNotBlank(), onClick = {
                        fun handle(r: ImportResult, src: String) {
                            when (r) {
                                is ImportResult.Ok -> onAdded(r.list.map { it.copy(sourceUrl = src) }, r.msg)
                                is ImportResult.NeedPassword -> { needPass = true; err = "This file is password protected." }
                                is ImportResult.Fail -> err = r.why
                            }
                        }
                        val t = text.trim()
                        if (t.startsWith("http://") || t.startsWith("https://")) {
                            busy = true; err = ""
                            scope.launch {
                                val body = withContext(Dispatchers.IO) { runCatching { Importer.fetch(t) } }
                                busy = false
                                body.onSuccess { handle(Importer.run(it, pass.ifBlank { null }), t) }
                                body.onFailure { err = "Couldn't download that link: ${it.message}" }
                            }
                        } else handle(Importer.run(text, pass.ifBlank { null }), "")
                    }) { Text(if (busy) "Downloading…" else "Import") }
                }
            }

            // ---------------------------------------------------------------- WARP
            var warpBusy by remember { mutableStateOf(false) }
            Panel {
                Text("Free Cloudflare WARP", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("Creates a free WireGuard account with Cloudflare. No server needed.", color = WkMuted, fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
                OutlinedButton(enabled = !warpBusy, onClick = {
                    warpBusy = true
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { runCatching { Warp.create() } }
                        warpBusy = false
                        r.onSuccess { w -> AppLog.log("Added Cloudflare WARP"); onAdded(listOf(w), "") }
                        r.onFailure { e ->
                            AppLog.log("ERROR: WARP setup failed: ${e.message}")
                            err = "Couldn't create a WARP account (${e.message}). It may be blocked on your network."
                        }
                    }
                }) { Text(if (warpBusy) "Creating…" else "Add WARP") }
            }

            // ---------------------------------------------------------------- manual
            ManualForm(onSaved = { onAdded(listOf(it), "") })
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ManualForm(onSaved: (Profile) -> Unit) {
    var mode by remember { mutableStateOf("ssl") }
    var menu by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var sni by remember { mutableStateOf("") }
    var proxy by remember { mutableStateOf("") }
    var ns by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    var vId by remember { mutableStateOf("") }
    var vSni by remember { mutableStateOf("") }
    var vNet by remember { mutableStateOf("tcp") }
    var vNetMenu by remember { mutableStateOf(false) }
    var vPath by remember { mutableStateOf("") }
    var vTls by remember { mutableStateOf(true) }
    var vFlow by remember { mutableStateOf(false) }
    var vAid by remember { mutableStateOf("0") }
    var vCipher by remember { mutableStateOf("aes-256-gcm") }
    var vCipherMenu by remember { mutableStateOf(false) }
    var wgPriv by remember { mutableStateOf("") }
    var wgAddr by remember { mutableStateOf("") }
    var wgDns by remember { mutableStateOf("1.1.1.1") }
    var wgPeerKey by remember { mutableStateOf("") }
    var wgEndpoint by remember { mutableStateOf("") }
    var wgAllowed by remember { mutableStateOf("0.0.0.0/0") }
    var wgPsk by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }

    fun enc(s: String) = java.net.URLEncoder.encode(s.trim(), "UTF-8")
    fun save() {
        val nm = name.ifBlank { host.ifBlank { ns } }.trim()
        if (nm.isBlank()) { err = "Enter a name."; return }
        val netSuffix = if (vNet != "tcp") "&type=$vNet" + (if (vPath.isNotBlank()) "&path=${enc(vPath)}" else "") +
            (if (host.isNotBlank()) "&host=${enc(host)}" else "") else ""
        val url = when (mode) {
            "ssl" -> "ssh://${enc(user)}:${enc(pass)}@${host.trim()}:${port.ifBlank { "443" }.trim()}?sni=${enc(sni)}#${enc(nm)}"
            "ssh" -> "ssh://${enc(user)}:${enc(pass)}@${host.trim()}:${port.ifBlank { "22" }.trim()}" +
                (if (proxy.isNotBlank()) "?proxy=${enc(proxy)}" else "") + "#${enc(nm)}"
            "slowdns" -> "slowdns://${enc(user)}:${enc(pass)}@${ns.trim()}?key=${enc(key)}#${enc(nm)}"
            "vless" -> "vless://${vId.trim()}@${host.trim()}:${port.ifBlank { "443" }.trim()}" +
                "?encryption=none&security=${if (vTls) "tls" else "none"}" + (if (vTls && vSni.isNotBlank()) "&sni=${enc(vSni)}" else "") +
                (if (vFlow) "&flow=xtls-rprx-vision" else "") + netSuffix + "#${enc(nm)}"
            "vmess" -> {
                val j = org.json.JSONObject().put("v", "2").put("ps", nm).put("add", host.trim())
                    .put("port", port.ifBlank { "443" }).put("id", vId.trim()).put("aid", vAid.ifBlank { "0" })
                    .put("scy", "auto").put("net", vNet).put("type", "none").put("host", host.trim())
                    .put("path", vPath).put("tls", if (vTls) "tls" else "").put("sni", vSni)
                "vmess://" + android.util.Base64.encodeToString(j.toString().toByteArray(), android.util.Base64.NO_WRAP)
            }
            "trojan" -> "trojan://${enc(vId)}@${host.trim()}:${port.ifBlank { "443" }.trim()}?sni=${enc(vSni.ifBlank { host.trim() })}" + netSuffix + "#${enc(nm)}"
            "ss" -> "ss://" + android.util.Base64.encodeToString("$vCipher:$vId".toByteArray(), android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING) +
                "@${host.trim()}:${port.ifBlank { "8388" }.trim()}#${enc(nm)}"
            "wg" -> if (link.isNotBlank()) link else
                "[Interface]\nPrivateKey = ${wgPriv.trim()}\nAddress = ${wgAddr.trim()}\nDNS = ${wgDns.trim()}\n\n" +
                "[Peer]\nPublicKey = ${wgPeerKey.trim()}\n" + (if (wgPsk.isNotBlank()) "PresharedKey = ${wgPsk.trim()}\n" else "") +
                "AllowedIPs = ${wgAllowed.trim()}\nEndpoint = ${wgEndpoint.trim()}\n"
            else -> link
        }
        val builtin = if (mode == "slowdns" && ns.isBlank()) Builtin.slowDns() else null
        val parsed = builtin?.copy(id = UUID.randomUUID().toString())
            ?: runCatching { LinkParser.parseAny(url).firstOrNull() }.getOrNull()
        if (parsed == null) { err = "Those details couldn't be read. Check the fields."; return }
        onSaved(parsed.copy(name = nm))
    }

    @Composable
    fun field(value: String, label: String, hint: String = "", digits: Boolean = false, set: (String) -> Unit) {
        OutlinedTextField(value, { set(if (digits) it.filter { c -> c.isDigit() } else it); err = "" }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(label) }, placeholder = { if (hint.isNotEmpty()) Text(hint) })
    }

    Panel {
        Text("Enter details", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            field(name, "Name") { name = it }
            Box {
                OutlinedButton(onClick = { menu = true }, Modifier.fillMaxWidth()) { Text(MODES.first { it.first == mode }.second + "  ▾") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    MODES.forEach { (k, l) -> DropdownMenuItem(text = { Text(l) }, onClick = { mode = k; menu = false; err = "" }) }
                }
            }
            when (mode) {
                "ssl", "ssh" -> {
                    field(host, "SSH host") { host = it }
                    field(port, "Port", if (mode == "ssl") "443" else "22", true) { port = it }
                    field(user, "Username") { user = it }
                    field(pass, "Password") { pass = it }
                    if (mode == "ssl") field(sni, "SNI host", "e.g. m.google.com") { sni = it }
                    else field(proxy, "HTTP proxy (optional)", "host:port") { proxy = it }
                }
                "slowdns" -> {
                    if (Builtin.slowDns() != null) Text("Leave the nameserver empty to use the built-in Whitekid SlowDNS server.", color = WkMuted, fontSize = 12.sp)
                    field(ns, "Nameserver domain", "ns.example.com") { ns = it }
                    field(key, "Server public key (hex)") { key = it }
                    field(user, "SSH username") { user = it }
                    field(pass, "SSH password") { pass = it }
                }
                "vless", "vmess", "trojan" -> {
                    field(host, "Address", "server.example.com") { host = it }
                    field(port, "Port", "443", true) { port = it }
                    field(vId, if (mode == "trojan") "Password" else "UUID") { vId = it }
                    if (mode == "vmess") field(vAid, "Alter ID", "0", true) { vAid = it }
                    Box {
                        OutlinedButton(onClick = { vNetMenu = true }, Modifier.fillMaxWidth()) { Text("Network: ${vNet.uppercase()}  ▾") }
                        DropdownMenu(expanded = vNetMenu, onDismissRequest = { vNetMenu = false }) {
                            listOf("tcp", "ws", "grpc").forEach { n -> DropdownMenuItem(text = { Text(n.uppercase()) }, onClick = { vNet = n; vNetMenu = false }) }
                        }
                    }
                    if (vNet != "tcp") field(vPath, if (vNet == "grpc") "Service name" else "Path", "/ws") { vPath = it }
                    Row(Modifier.fillMaxWidth().clickable { vTls = !vTls }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(vTls, { vTls = it }); Text("TLS")
                    }
                    if (vTls || mode == "trojan") field(vSni, "SNI (optional)", host.ifBlank { "same as address" }) { vSni = it }
                    if (mode == "vless") Row(Modifier.fillMaxWidth().clickable { vFlow = !vFlow }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(vFlow, { vFlow = it }); Text("Flow: xtls-rprx-vision")
                    }
                }
                "ss" -> {
                    field(host, "Address") { host = it }
                    field(port, "Port", "8388", true) { port = it }
                    Box {
                        OutlinedButton(onClick = { vCipherMenu = true }, Modifier.fillMaxWidth()) { Text("Cipher: $vCipher  ▾") }
                        DropdownMenu(expanded = vCipherMenu, onDismissRequest = { vCipherMenu = false }) {
                            listOf("aes-256-gcm", "aes-128-gcm", "chacha20-ietf-poly1305", "2022-blake3-aes-256-gcm").forEach { m ->
                                DropdownMenuItem(text = { Text(m) }, onClick = { vCipher = m; vCipherMenu = false })
                            }
                        }
                    }
                    field(vId, "Password") { vId = it }
                }
                "wg" -> {
                    field(wgPriv, "Private key") { wgPriv = it }
                    field(wgAddr, "Address", "10.0.0.2/32") { wgAddr = it }
                    field(wgDns, "DNS") { wgDns = it }
                    field(wgPeerKey, "Peer public key") { wgPeerKey = it }
                    field(wgPsk, "Preshared key (optional)") { wgPsk = it }
                    field(wgEndpoint, "Endpoint", "host:port") { wgEndpoint = it }
                    field(wgAllowed, "Allowed IPs") { wgAllowed = it }
                    OutlinedTextField(link, { link = it; err = "" }, Modifier.fillMaxWidth().heightIn(min = 90.dp),
                        label = { Text("Or paste the whole WireGuard config") })
                }
            }
            if (err.isNotEmpty()) Text(err, color = WkRed, fontSize = 12.sp)
            Button(onClick = { save() }, Modifier.fillMaxWidth()) { Text("Save server") }
        }
    }
}
