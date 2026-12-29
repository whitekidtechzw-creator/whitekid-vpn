package zw.whitekid.vpn.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import zw.whitekid.vpn.BuildConfig
import zw.whitekid.vpn.data.AppLog
import zw.whitekid.vpn.data.Store
import zw.whitekid.vpn.vpn.DnsBench
import zw.whitekid.vpn.vpn.VpnController

private fun privateDnsPinned(ctx: Context): Boolean =
    runCatching { Settings.Global.getString(ctx.contentResolver, "private_dns_mode") }.getOrNull() == "hostname"

private fun ignoringBattery(ctx: Context): Boolean =
    runCatching { ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName) }.getOrDefault(false)

@Composable
fun SettingsScreen(connected: Boolean) {
    val ctx = LocalContext.current
    var showLogs by remember { mutableStateOf(false) }
    var showApps by remember { mutableStateOf(false) }
    var showBench by remember { mutableStateOf(false) }
    var dns by remember { mutableStateOf(Store.dns) }
    var adBlock by remember { mutableStateOf(Store.adBlock) }
    var split by remember { mutableStateOf(Store.splitEnabled) }
    var splitOnly by remember { mutableStateOf(Store.splitOnly) }
    var sleep by remember { mutableStateOf(Store.sleepMinutes) }
    var autoNet by remember { mutableStateOf(Store.autoNet) }
    var battery by remember { mutableStateOf(ignoringBattery(ctx)) }
    val pinned = remember { privateDnsPinned(ctx) }

    fun applyNow() { if (connected) VpnController.reconnectNow() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Text("Settings", fontWeight = FontWeight.Bold, fontSize = 24.sp, modifier = Modifier.padding(top = 12.dp))

        // ------------------------------------------------------------------------------------------------ look
        SectionTitle("Appearance")
        Panel {
            var themeMode by remember { mutableStateOf(Store.themeMode) }
            Text("Theme", color = WkMuted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
            ChipRow(listOf("Follow phone", "Light", "Dark"), themeMode) { themeMode = it; Store.themeMode = it; wkThemeMode.intValue = it }
            Text("Colour", color = WkMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
            ChipRow(WK_THEMES, wkAccentIndex.intValue) { Store.accent = it; wkAccentIndex.intValue = it }
        }

        // ------------------------------------------------------------------------------------------------ DNS
        SectionTitle("DNS")
        Panel {
            StoreToggle("Fast DNS", "Answers every lookup instantly and lets the server resolve the real name, like other VPN apps. " +
                "Turn it off only if a site or app fails to load.", { Store.fastDns }) { Store.fastDns = it; applyNow() }
            Spacer(Modifier.height(6.dp))
            Text("Resolver", color = WkMuted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
            val presets = Store.DNS_PRESETS.entries.toList()
            val sel = if (adBlock) -1 else presets.indexOfFirst { it.value == dns }
            ChipRow(presets.map { it.key }, sel) { i ->
                dns = presets[i].value; adBlock = false
                VpnController.switchDns(presets[i].value)
            }
            Text("Used for the server's own name and when Fast DNS is off.", color = WkMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(6.dp))
            ToggleRow("Block ads and trackers", "Uses AdGuard DNS.", adBlock) { adBlock = it; Store.adBlock = it; applyNow() }
            StoreToggle("Pick the fastest resolver", "Tests the public resolvers each time you connect.", { Store.autoDns }) { Store.autoDns = it }
            StoreToggle("Secure DNS (DoH)", "Encrypts lookups. Applies when Fast DNS is off.", { Store.doh }) { Store.doh = it; applyNow() }
            OutlinedButton(onClick = { showBench = true }, Modifier.padding(top = 6.dp)) { Text("Test DNS speed") }
            if (pinned) {
                Spacer(Modifier.height(10.dp))
                Text("Android Private DNS is pinned to a hostname. That bypasses the VPN's DNS and can make everything look offline. " +
                    "Set it to Automatic or Off.", color = WkWarn, fontSize = 12.sp, lineHeight = 16.sp)
                TextButton(onClick = {
                    runCatching { ctx.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }) { Text("Open network settings") }
            }
        }

        // ------------------------------------------------------------------------------------------------ connection
        SectionTitle("Connection")
        Panel {
            StoreToggle("Auto-reconnect", "Brings the VPN back after a drop or a network change.", { Store.autoReconnect }) { Store.autoReconnect = it }
            StoreToggle("Auto-pick a working server", "If a server keeps failing, tries your other servers until one connects.", { Store.failover }) { Store.failover = it }
            StoreToggle("Kill switch", "Blocks traffic while the tunnel is rebuilding instead of leaking it.", { Store.killSwitch }) { Store.killSwitch = it }
            StoreToggle("Stay awake in the background", "Keeps the CPU and Wi-Fi from sleeping while connected.", { Store.stayAlive }) { Store.stayAlive = it }
            StoreToggle("Connect when the app opens", "", { Store.autoConnect }) { Store.autoConnect = it }
            StoreToggle("Connect after the phone restarts", "", { Store.connectOnBoot }) { Store.connectOnBoot = it }
            Text("Auto-connect works on", color = WkMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp, bottom = 6.dp))
            ChipRow(listOf("Any network", "Mobile data", "Wi-Fi"), autoNet) { autoNet = it; Store.autoNet = it }
            Text("Sleep timer", color = WkMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
            val mins = listOf(0, 30, 60, 120, 240)
            ChipRow(listOf("Off", "30 min", "1 h", "2 h", "4 h"), mins.indexOf(sleep)) { sleep = mins[it]; Store.sleepMinutes = mins[it] }
            StoreToggle("WhatsApp-only DNS", "Only WhatsApp uses the VPN, with Google DNS 8.8.8.8.", { Store.waOnly }) { Store.waOnly = it; applyNow() }
        }

        // ------------------------------------------------------------------------------------------------ apps
        SectionTitle("Apps")
        Panel {
            ToggleRow("Split tunneling", "Choose which apps use the VPN.", split) { split = it; Store.splitEnabled = it }
            if (split) {
                Text("Mode", color = WkMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp, bottom = 6.dp))
                ChipRow(listOf("Chosen apps skip the VPN", "Only chosen apps use it"), if (splitOnly) 1 else 0) { splitOnly = it == 1; Store.splitOnly = splitOnly }
                OutlinedButton(onClick = { showApps = true }, Modifier.padding(top = 10.dp)) { Text("Choose apps (${Store.bypassApps.size})") }
            }
        }

        // ------------------------------------------------------------------------------------------------ stability
        SectionTitle("Keep it running")
        Panel {
            Text("Android can stop background apps to save battery. These two switches stop it from killing your VPN.", color = WkMuted, fontSize = 12.sp, lineHeight = 16.sp)
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = !battery, onClick = {
                    runCatching {
                        ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                    battery = ignoringBattery(ctx)
                }) { Text(if (battery) "Battery: unrestricted" else "Allow background use") }
                OutlinedButton(onClick = {
                    runCatching { ctx.startActivity(Intent(Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        .onFailure { Toast.makeText(ctx, "Open Settings > Network > VPN", Toast.LENGTH_LONG).show() }
                }) { Text("Always-on VPN") }
            }
            Text("In the VPN settings, tap the gear next to Whitekid VPN and turn on Always-on VPN and Block connections without VPN for a system-level kill switch.",
                color = WkMuted, fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 8.dp))
        }

        // ------------------------------------------------------------------------------------------------ about
        SectionTitle("Help")
        HelpExtras()
        Panel {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showLogs = true }) { Text("Connection logs") }
                OutlinedButton(onClick = { open(ctx, TELEGRAM) }) { Text("Telegram") }
            }
            Text("Whitekid VPN ${BuildConfig.VERSION_NAME} • by Whitekid Tech", color = WkMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
            Text("This app is a client. You need your own server or config; speed and access depend on your network and provider.",
                color = WkMuted, fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.height(28.dp))
    }

    if (showLogs) LogsDialog { showLogs = false }
    if (showApps) AppPicker { showApps = false }
    if (showBench) DnsBenchDialog(onClose = { showBench = false }) { name, servers ->
        dns = servers; adBlock = false
        VpnController.switchDns(servers)
        Toast.makeText(ctx, "Using $name", Toast.LENGTH_SHORT).show()
        showBench = false
    }
}

@Composable
private fun DnsBenchDialog(onClose: () -> Unit, onUse: (String, String) -> Unit) {
    var results by remember { mutableStateOf<List<DnsBench.Result>?>(null) }
    LaunchedEffect(Unit) {
        results = withContext(Dispatchers.IO) { runCatching { DnsBench.run() }.getOrDefault(emptyList()) }
        AppLog.log("DNS speed test: " + results.orEmpty().joinToString { "${it.name} ${it.ms} ms" })
    }
    AlertDialog(
        onDismissRequest = onClose, containerColor = WkCard, title = { Text("DNS speed") },
        text = {
            val r = results
            when {
                r == null -> Text("Testing resolvers…", color = WkMuted)
                r.isEmpty() -> Text("No resolver answered. Check your connection (turn the VPN off for an honest test).", color = WkMuted)
                else -> LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(r) { x ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(x.name, fontWeight = FontWeight.SemiBold)
                                Text("${x.ms} ms", color = if (x.ms < 80) WkOk else WkMuted, fontSize = 12.sp)
                            }
                            TextButton(onClick = { onUse(x.name, x.servers) }) { Text("Use") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } }
    )
}
