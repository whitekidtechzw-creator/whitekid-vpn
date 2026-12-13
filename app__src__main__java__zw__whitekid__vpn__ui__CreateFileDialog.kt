package zw.whitekid.vpn.ui

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.core.content.FileProvider
import zw.whitekid.vpn.data.Clock
import zw.whitekid.vpn.data.Profile
import zw.whitekid.vpn.data.WkFile
import java.io.File

/**
 * Creates a Whitekid share file (.wkdvpn) from the servers on this phone and opens the Android share sheet, so it can be sent
 * through Telegram, WhatsApp, Files, and so on. Servers that were imported as "locked" are not offered: re-sharing them
 * would defeat the lock their creator chose.
 */
@Composable
fun CreateFileDialog(profiles: List<Profile>, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val shareable = profiles.filter { !it.locked }
    val picked = remember { mutableStateOf(shareable.map { it.id }.toSet()) }
    var days by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var dataMb by remember { mutableStateOf("") }
    var device by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var lock by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }

    fun create() {
        val chosen = shareable.filter { it.id in picked.value }
        if (chosen.isEmpty()) { err = "Pick at least one server."; return }
        val d = days.trim().toLongOrNull()
        if (days.isNotBlank() && (d == null || d <= 0)) { err = "Days must be a number above 0, or empty for no expiry."; return }
        val mb = dataMb.trim().toLongOrNull()
        if (dataMb.isNotBlank() && (mb == null || mb <= 0)) { err = "Data limit must be a number of MB, or empty."; return }
        try {
            val expires = if (d != null) Clock.now() + d * 86_400_000L else 0L
            val code = WkFile.encode(chosen, expires, note.trim(), lock, password.ifEmpty { null }, device, mb ?: 0L)
            val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
            dir.listFiles()?.forEach { runCatching { it.delete() } }     // only the newest file is kept
            val name = (if (chosen.size == 1) chosen[0].name else "Whitekid servers").replace(Regex("[^A-Za-z0-9._-]+"), "_").trim('_').ifEmpty { "servers" }
            val f = File(dir, "$name.wkdvpn").apply { writeText(code) }
            val uri = FileProvider.getUriForFile(ctx, "zw.whitekid.vpn.files", f)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(Intent.createChooser(send, "Share server file").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            onClose()
        } catch (e: Exception) {
            err = "Couldn't create the file (${e.message ?: e.javaClass.simpleName})."
        }
    }

    AlertDialog(
        onDismissRequest = onClose, containerColor = WkCard,
        title = { Text("Create server file") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                if (shareable.isEmpty()) {
                    Text("There are no servers to share. Locked servers can't be shared again.", color = WkMuted)
                } else {
                    Text("Servers to include", color = WkMuted, fontSize = 12.sp)
                    shareable.forEach { p ->
                        Row(Modifier.fillMaxWidth().clickable {
                            picked.value = if (p.id in picked.value) picked.value - p.id else picked.value + p.id
                        }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = p.id in picked.value, onCheckedChange = {
                                picked.value = if (it) picked.value + p.id else picked.value - p.id
                            })
                            Text(p.name, maxLines = 1)
                        }
                    }
                    Spacer(Modifier.padding(top = 6.dp))
                    OutlinedTextField(days, { days = it.filter(Char::isDigit) }, label = { Text("Valid for (days, empty = no expiry)") },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(dataMb, { dataMb = it.filter(Char::isDigit) }, label = { Text("Data limit in MB (empty = none)") },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    OutlinedTextField(note, { note = it }, label = { Text("Note for the user (optional)") },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    OutlinedTextField(device, { device = it }, label = { Text("Lock to device ID (optional)") },
                        singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    OutlinedTextField(password, { password = it }, label = { Text("Password to open it (optional)") },
                        singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    Row(Modifier.fillMaxWidth().clickable { lock = !lock }.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = lock, onCheckedChange = { lock = it })
                        Spacer(Modifier.width(2.dp))
                        Text("Hide host and keys from the user", fontSize = 14.sp)
                    }
                }
                if (err.isNotEmpty()) Text(err, color = WkRed, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { if (shareable.isNotEmpty()) Button(onClick = { create() }) { Text("Create & share") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Close") } }
    )
}
