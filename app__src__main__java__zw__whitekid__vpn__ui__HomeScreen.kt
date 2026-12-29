package zw.whitekid.vpn.ui

import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import zw.whitekid.vpn.data.Store
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import zw.whitekid.vpn.R
import zw.whitekid.vpn.data.Profile
import zw.whitekid.vpn.data.Proto
import zw.whitekid.vpn.vpn.Status
import zw.whitekid.vpn.vpn.VpnController
import zw.whitekid.vpn.vpn.VpnState
import zw.whitekid.vpn.vpn.rateText

@Composable
fun HomeScreen(current: Profile?, status: Status, onToggle: () -> Unit, onServers: () -> Unit, onAdd: () -> Unit, onGotServer: (Profile) -> Unit) {
    val message by VpnState.message.collectAsState()
    val step by VpnState.step.collectAsState()
    val seconds by VpnState.seconds.collectAsState()
    val rx by VpnState.rxBytes.collectAsState()
    val tx by VpnState.txBytes.collectAsState()
    val rxSpeed by VpnState.rxSpeed.collectAsState()
    val txSpeed by VpnState.txSpeed.collectAsState()
    val ping by VpnState.pingMs.collectAsState()
    val exit by VpnState.exitInfo.collectAsState()
    val protection by VpnState.protection.collectAsState()
    val dnsNote by VpnState.dnsNote.collectAsState()
    val graph by VpnState.speedHistory.collectAsState()
    val reconnects by VpnState.reconnects.collectAsState()
    val lastDrop by VpnState.lastDrop.collectAsState()

    val col = statusColor(status)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        // header
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.logo), null, Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Whitekid VPN", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("by Whitekid Tech", color = WkMuted, fontSize = 11.sp)
            }
            val chip = when (status) { Status.CONNECTED -> "Protected"; Status.CONNECTING -> "Working"; Status.ERROR -> "Problem"; Status.IDLE -> "Off" }
            Row(Modifier.clip(RoundedCornerShape(50)).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Dot(col); Spacer(Modifier.width(6.dp)); Text(chip, color = col, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Spacer(Modifier.height(18.dp))
        PowerButton(status, onToggle)
        FirstRunNotice()
        ToolsPanel(current, status, onGotServer)
        Spacer(Modifier.height(8.dp))
        var waOnly by remember { mutableStateOf(Store.waOnly) }
        val ctx = LocalContext.current
        Panel {
            ToggleRow("WhatsApp-only DNS", if (waOnly) "Ready: Google 8.8.8.8 for WhatsApp. Other apps use your normal network."
                else "Off: the VPN follows your app settings.", waOnly) {
                waOnly = it; Store.waOnly = it
                if (status != Status.IDLE) VpnController.reconnectNow()
            }
            if (status == Status.CONNECTED) TextButton(onClick = {
                val i = ctx.packageManager.getLaunchIntentForPackage("com.whatsapp")
                    ?: ctx.packageManager.getLaunchIntentForPackage("com.whatsapp.w4b")
                if (i != null) ctx.startActivity(i)
            }) { Text("Open WhatsApp") }
        }
        Spacer(Modifier.height(8.dp))

        // status text
        when (status) {
            Status.IDLE -> {
                Text(if (current == null) "Add a server to start" else "Tap to connect", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("Your traffic is not protected", color = WkMuted, fontSize = 13.sp)
            }
            Status.CONNECTING -> {
                Text(step.ifBlank { "Connecting…" }, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = WkWarn, textAlign = TextAlign.Center)
                if (reconnects > 0) Text("Restored $reconnects time(s)" + if (lastDrop.isNotBlank()) " • last: $lastDrop" else "", color = WkMuted, fontSize = 12.sp)
                else Text("This usually takes a few seconds", color = WkMuted, fontSize = 13.sp)
            }
            Status.CONNECTED -> {
                Text(fmtDur(seconds), fontSize = 34.sp, fontWeight = FontWeight.Bold, color = WkOk)
                Text("Connected and protected", color = WkMuted, fontSize = 13.sp)
            }
            Status.ERROR -> {
                Text("Couldn't connect", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = WkRed)
                Text(message.ifBlank { "Something went wrong. Open Settings > Logs for details." }, color = WkMuted, fontSize = 13.sp,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
            }
        }

        Spacer(Modifier.height(22.dp))

        // server card
        if (current == null) {
            Panel {
                Text("No servers yet", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("Paste a link, import a file or enter the details by hand.", color = WkMuted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
                Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Text("Add a server") }
            }
        } else {
            Panel(onClick = if (status == Status.IDLE || status == Status.ERROR) onServers else null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("SERVER", color = WkMuted, fontSize = 11.sp, letterSpacing = 1.sp)
                        Text(current.name, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1)
                        Text(current.proto.label + (current.expiryText()?.let { " • $it" } ?: ""), color = WkMuted, fontSize = 12.sp)
                    }
                    if (status == Status.CONNECTED && ping >= 0) {
                        val slow = current.proto == Proto.SLOWDNS
                        val good = if (slow) ping < 1500 else ping < 250
                        Text("$ping ms", color = if (good) WkOk else WkWarn, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    } else if (status == Status.IDLE || status == Status.ERROR) {
                        Text("Change", color = WkAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        if (status == Status.CONNECTED) {
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Stat("DOWNLOAD", rateText(rxSpeed), bytes(rx), Modifier.weight(1f))
                Stat("UPLOAD", rateText(txSpeed), bytes(tx), Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            Panel {
                SpeedGraph(graph)
            }
            Spacer(Modifier.height(12.dp))
            Panel {
                Text("YOUR CONNECTION", color = WkMuted, fontSize = 11.sp, letterSpacing = 1.sp)
                Text(if (Store.waOnly) "WhatsApp is on the VPN" else exit.ifBlank { "Checking your exit IP…" }, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                if (protection.isNotBlank()) {
                    val warn = protection.startsWith("Warning")
                    Text(protection, color = if (warn) WkWarn else WkOk, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("DNS", color = WkMuted, fontSize = 11.sp, letterSpacing = 1.sp)
                        val bad = dnsNote.startsWith("⚠")
                        Text(dnsNote.ifBlank { "Checking DNS…" }, fontSize = 13.sp, color = if (bad) WkWarn else WkText,
                            modifier = Modifier.padding(top = 4.dp))
                    }
                    TextButton(onClick = { VpnController.retestDns() }) { Text("Retest") }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
