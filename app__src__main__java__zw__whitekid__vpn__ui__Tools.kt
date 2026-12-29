package zw.whitekid.vpn.ui

import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import zw.whitekid.vpn.data.Profile
import zw.whitekid.vpn.vpn.DnsBench
import zw.whitekid.vpn.vpn.HealthCheck
import zw.whitekid.vpn.vpn.Status
import zw.whitekid.vpn.vpn.VpnController
import zw.whitekid.vpn.vpn.Warp

/** One-tap tools on the Connect screen. */
@Composable
fun ToolsPanel(current: Profile?, status: Status, onGotServer: (Profile) -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }

    fun <T> task(wait: String, work: () -> T, done: (T) -> String) {
        busy = true; result = wait
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching(work) }
            result = r.fold({ done(it) }, { "That didn't work: ${it.message}" })
            busy = false
        }
    }

    Panel {
        Text("TOOLS", color = WkMuted, fontSize = 11.sp)
        OutlinedButton(enabled = !busy, onClick = {
            task("Getting a free server…", { Warp.create() }) { onGotServer(it); "Cloudflare WARP added. Tap the power button." }
        }) { Text("Get free server (WARP)") }
        OutlinedButton(enabled = !busy, onClick = {
            task("Testing DNS…", { DnsBench.fastest() ?: error("no resolver answered") }) {
                VpnController.switchDns(it.servers)
                "Fastest: ${it.name}, ${it.ms} ms. Saved. WhatsApp-only mode still uses Google."
            }
        }) { Text("Use fastest DNS") }
        OutlinedButton(enabled = !busy && status == Status.CONNECTED && current != null, onClick = {
            val p = current ?: return@OutlinedButton
            task("Testing speed, up to 20 seconds…", { HealthCheck.fullTest(p) }) { it.text() }
        }) { Text("Speed test") }
        if (result.isNotBlank()) Text(result, fontSize = 13.sp)
    }
}
