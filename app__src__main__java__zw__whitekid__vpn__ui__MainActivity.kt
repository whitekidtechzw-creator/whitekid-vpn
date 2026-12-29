package zw.whitekid.vpn.ui

import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import zw.whitekid.vpn.data.AppLog
import zw.whitekid.vpn.data.Builtin
import zw.whitekid.vpn.data.NetInfo
import zw.whitekid.vpn.data.Profile
import zw.whitekid.vpn.data.Store
import zw.whitekid.vpn.vpn.Status
import zw.whitekid.vpn.vpn.VpnController
import zw.whitekid.vpn.vpn.VpnState

class MainActivity : ComponentActivity() {
    private val incoming = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        wkThemeMode.intValue = Store.themeMode; wkAccentIndex.intValue = Store.accent
        readIntent(intent)
        setContent { WkTheme { Surface(Modifier.fillMaxSize(), color = WkBg) { WkApp(incoming) } } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIntent(intent)
    }

    /** A .wkdvpn / .wkp file opened from Telegram / Files lands here and goes straight to the import screen. */
    private fun readIntent(i: Intent?) {
        val u = i?.data ?: return
        if (i.action != Intent.ACTION_VIEW) return
        runCatching {
            contentResolver.openInputStream(u)?.bufferedReader()?.use { r ->
                r.readText().take(500_000).takeIf { it.isNotBlank() }   // readText: one read() can return half a file
            }
        }.getOrNull()?.let { incoming.value = it }
    }
}

@Composable
fun WkApp(incoming: MutableState<String?>) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    val profiles = remember { mutableStateListOf<Profile>().apply { addAll(Store.profiles()) } }
    var selected by remember { mutableStateOf(Store.selectedId) }
    var tab by remember { mutableIntStateOf(0) }
    var adding by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Profile?>(null) }
    var clipAsk by remember { mutableStateOf(false) }
    var passFor by remember { mutableStateOf<Profile?>(null) }
    val unlocked = remember { mutableSetOf<String>() }
    val status by VpnState.status.collectAsState()

    val current = profiles.firstOrNull { it.id == selected } ?: profiles.firstOrNull()
    fun persist() = Store.saveProfiles(profiles.toList())
    fun select(id: String) { selected = id; Store.selectedId = id }
    fun added(found: List<Profile>, msg: String) {
        profiles.addAll(found); persist()
        AppLog.log("Added ${found.size} server(s)")
        if (found.isNotEmpty()) select(found.first().id)
        Toast.makeText(ctx, "Added ${found.size} server(s)" + if (msg.isNotBlank()) "\n$msg" else "", Toast.LENGTH_LONG).show()
        adding = false; incoming.value = null; clipAsk = false; tab = 0
    }

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) { if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS) }

    val vpnConsent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == android.app.Activity.RESULT_OK) (pending ?: current)?.let { p -> VpnController.connect(ctx, p) }
        pending = null
    }
    fun startConnect(p: Profile) {
        if (p.passwordHash.isNotEmpty() && p.id !in unlocked) { passFor = p; return }
        val i = VpnService.prepare(ctx)
        if (i != null) { pending = p; vpnConsent.launch(i) } else VpnController.connect(ctx, p)
    }
    fun toggle() {
        if (Store.haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (status == Status.CONNECTED || status == Status.CONNECTING) { VpnController.disconnect(ctx); return }
        if (current == null) { adding = true; return }
        startConnect(current)
    }

    // the owner's built-in SlowDNS server (set at build time) is always available
    LaunchedEffect(Unit) {
        if (Builtin.ensure(profiles)) {
            persist()
            if (selected.isEmpty()) select("builtin_slowdns")
        }
    }
    // refresh servers that came from a config link, at most every 6 hours
    LaunchedEffect(Unit) {
        if (System.currentTimeMillis() - Store.lastLinkUpdate > 6 * 3_600_000L && profiles.any { it.sourceUrl.isNotBlank() }) {
            refreshLinks(profiles); persist()
        }
    }
    LaunchedEffect(Unit) {
        if (Store.autoConnect && status == Status.IDLE && current != null && NetInfo.ruleAllows(ctx, Store.autoNet)) { delay(800); startConnect(current) }
    }
    // copied a server link? offer to import it when the app gets focus
    DisposableEffect(view) {
        fun look() {
            val cm = ctx.getSystemService(ClipboardManager::class.java) ?: return
            val t = runCatching { cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.trim() }.getOrNull() ?: return
            if (t.isEmpty() || t.length > 4000 || t.hashCode() == Store.lastClip) return
            if (Regex("^((vless|vmess|trojan|ss|ssh|slowdns)://|wk1:)", RegexOption.IGNORE_CASE).containsMatchIn(t)) {
                Store.lastClip = t.hashCode(); clipAsk = true; incoming.value = t
            }
        }
        val l = android.view.ViewTreeObserver.OnWindowFocusChangeListener { has -> if (has) look() }
        view.viewTreeObserver.addOnWindowFocusChangeListener(l)
        if (view.hasWindowFocus()) look()
        onDispose { runCatching { view.viewTreeObserver.removeOnWindowFocusChangeListener(l) } }
    }

    BackHandler(enabled = adding || tab != 0) {
        if (adding) adding = false else tab = 0
    }

    if (adding) {
        AddServerScreen(onClose = { adding = false }) { found, msg -> added(found, msg) }
    } else {
        Scaffold(
            containerColor = WkBg,
            bottomBar = {
                NavigationBar(containerColor = WkCard) {
                    val colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = WkAccent, selectedTextColor = WkAccent, indicatorColor = WkAccent.copy(alpha = 0.16f),
                        unselectedIconColor = WkMuted, unselectedTextColor = WkMuted
                    )
                    NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Default.Home, null) }, label = { Text("Connect") }, colors = colors)
                    NavigationBarItem(tab == 1, { tab = 1 }, { Icon(Icons.Default.Place, null) }, label = { Text("Servers") }, colors = colors)
                    NavigationBarItem(tab == 2, { tab = 2 }, { Icon(Icons.Default.Settings, null) }, label = { Text("Settings") }, colors = colors)
                }
            }
        ) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                when (tab) {
                    0 -> HomeScreen(current, status, ::toggle, onServers = { tab = 1 }, onAdd = { adding = true }, onGotServer = { added(listOf(it), "") })
                    1 -> ServersScreen(profiles, current?.id ?: "", status,
                        onSelect = { select(it) }, onAdd = { adding = true },
                        onImportText = { clipAsk = false; incoming.value = it }, onChanged = { persist() })
                    else -> SettingsScreen(status == Status.CONNECTED || status == Status.CONNECTING)
                }
            }
        }
    }

    incoming.value?.let { t ->
        ImportDialog(t, confirm = clipAsk, onClose = { incoming.value = null; clipAsk = false }) { found, msg -> added(found, msg) }
    }

    passFor?.let { pf ->
        PasswordDialog(pf, onClose = { passFor = null }) { unlocked.add(pf.id); passFor = null; startConnect(pf) }
    }
}
