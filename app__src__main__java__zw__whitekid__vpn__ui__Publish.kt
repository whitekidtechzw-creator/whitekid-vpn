package zw.whitekid.vpn.ui

import android.content.Context
import android.content.Intent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import zw.whitekid.vpn.data.AppLog
import zw.whitekid.vpn.data.Store

private const val PRIVACY = "Whitekid VPN sends the traffic you choose through the server you add. " +
    "That server's operator can see where it goes. The app checks your IP address with ipify.org or ipinfo.io, " +
    "uses public DNS resolvers, and uses Cloudflare and Google for connection and speed tests. " +
    "Your servers, settings and logs are stored on this phone. Logs leave it only if you share them."

private fun share(ctx: Context, title: String, text: String) {
    val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    runCatching { ctx.startActivity(Intent.createChooser(i, title)) }
}

/** Shown once, before first use: what the VPN does with your data. */
@Composable
fun FirstRunNotice() {
    var show by remember { mutableStateOf(!Store.consented) }
    val ctx = LocalContext.current
    if (show) AlertDialog(
        onDismissRequest = {},
        title = { Text("Before you start") },
        text = { Text(PRIVACY) },
        confirmButton = { TextButton(onClick = { Store.consented = true; show = false }) { Text("I agree") } },
        dismissButton = { TextButton(onClick = { (ctx.findActivity())?.finish() }) { Text("Exit") } }
    )
}

@Composable
fun HelpExtras() {
    val ctx = LocalContext.current
    var privacy by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { share(ctx, "Share app", "Try Whitekid VPN. Get it from https://t.me/whitekidtechzw") }) { Text("Share the app") }
    OutlinedButton(onClick = { share(ctx, "Send log", AppLog.lines.value.takeLast(150).joinToString("\n")) }) { Text("Report a problem") }
    OutlinedButton(onClick = { privacy = true }) { Text("Privacy") }
    if (privacy) AlertDialog(
        onDismissRequest = { privacy = false },
        title = { Text("Privacy") },
        text = { Text(PRIVACY) },
        confirmButton = { TextButton(onClick = { privacy = false }) { Text("Close") } }
    )
}
