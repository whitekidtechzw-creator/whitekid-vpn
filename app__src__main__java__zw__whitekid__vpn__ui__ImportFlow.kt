package zw.whitekid.vpn.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import zw.whitekid.vpn.data.ImportResult
import zw.whitekid.vpn.data.Importer
import zw.whitekid.vpn.data.Profile

/**
 * Imports a server file (.wkp), a config link or a copied server link. Opened from "Import file" on the Servers tab,
 * from a .wkp opened in Telegram / Files, or when a server link is on the clipboard (then it asks first: [confirm]).
 */
@Composable
fun ImportDialog(text: String, confirm: Boolean, onClose: () -> Unit, onAdded: (List<Profile>, String) -> Unit) {
    var go by remember { mutableStateOf(!confirm) }
    var pass by remember { mutableStateOf("") }
    var needPass by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(!confirm) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(text, attempt, go) {
        if (!go) return@LaunchedEffect
        busy = true; err = ""
        val t = text.trim()
        val isUrl = t.startsWith("http://", ignoreCase = true) || t.startsWith("https://", ignoreCase = true)
        val res: ImportResult = withContext(Dispatchers.IO) {
            try {
                val input = if (isUrl) Importer.fetch(t) else text
                val r = Importer.run(input, pass.ifBlank { null })
                if (r is ImportResult.Ok) ImportResult.Ok(r.list.map { it.copy(sourceUrl = if (isUrl) t else "") }, r.msg) else r
            } catch (e: Exception) {
                ImportResult.Fail(if (isUrl) "Couldn't download that link: ${e.message ?: e.javaClass.simpleName}"
                    else "Couldn't read that: ${e.message ?: e.javaClass.simpleName}")
            }
        }
        busy = false
        when (res) {
            is ImportResult.Ok -> onAdded(res.list, res.msg)
            is ImportResult.NeedPassword -> { needPass = true; err = if (pass.isBlank()) "" else "Wrong password." }
            is ImportResult.Fail -> err = res.why
        }
    }

    AlertDialog(
        onDismissRequest = onClose, containerColor = WkCard,
        title = { Text(if (!go) "Import copied link?" else if (needPass) "Password required" else "Import server") },
        text = {
            Column {
                when {
                    !go -> Text("Whitekid VPN found a server link on your clipboard. Add it to your servers?", color = WkMuted, fontSize = 13.sp)
                    needPass -> {
                        Text("This file is password protected.", color = WkMuted, fontSize = 13.sp)
                        OutlinedTextField(pass, { pass = it; err = "" }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true,
                            label = { Text("File password") }, visualTransformation = PasswordVisualTransformation())
                    }
                    busy -> Text("Reading…", color = WkMuted, fontSize = 13.sp)
                }
                if (err.isNotEmpty()) Text(err, color = WkRed, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            when {
                !go -> Button(onClick = { go = true; busy = true }) { Text("Add") }
                needPass -> Button(enabled = !busy && pass.isNotBlank(), onClick = { attempt++ }) { Text(if (busy) "Checking…" else "Unlock") }
                !busy && err.isNotEmpty() -> TextButton(onClick = onClose) { Text("Close") }
            }
        },
        dismissButton = { if (!busy || needPass) TextButton(onClick = onClose) { Text(if (!go) "Not now" else "Cancel") } }
    )
}
