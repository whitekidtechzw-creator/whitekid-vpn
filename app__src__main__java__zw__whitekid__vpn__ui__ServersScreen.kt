package zw.whitekid.vpn.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import zw.whitekid.vpn.data.AppLog
import zw.whitekid.vpn.data.Importer
import zw.whitekid.vpn.data.ImportResult
import zw.whitekid.vpn.data.Profile
import zw.whitekid.vpn.data.Proto
import zw.whitekid.vpn.data.Store
import zw.whitekid.vpn.vpn.Pinger
import zw.whitekid.vpn.vpn.Status
import java.util.UUID

/** Re-downloads every server that came from a config link and swaps in the fresh list. */
suspend fun refreshLinks(list: MutableList<Profile>): Int {
    var n = 0
    for (u in list.mapNotNull { it.sourceUrl.ifBlank { null } }.distinct()) {
        val r = withContext(Dispatchers.IO) { runCatching { Importer.run(Importer.fetch(u), null) }.getOrNull() }
        if (r is ImportResult.Ok && r.list.isNotEmpty()) {
            val old = list.filter { it.sourceUrl == u }
            list.removeAll { it.sourceUrl == u }
            list.addAll(r.list.map { np -> np.copy(sourceUrl = u, id = old.firstOrNull { it.name == np.name }?.id ?: np.id) })
            n += r.list.size
        }
    }
    Store.lastLinkUpdate = System.currentTimeMillis()
    if (n > 0) AppLog.log("Updated $n server(s) from config links")
    return n
}

private fun protoColor(p: Proto) = when (p) {
    Proto.WIREGUARD -> WkOk
    Proto.SSH, Proto.SLOWDNS -> WkWarn
    else -> WkAccent
}

@Composable
fun ServersScreen(
    profiles: SnapshotStateList<Profile>, selectedId: String, status: Status,
    onSelect: (String) -> Unit, onAdd: () -> Unit, onImportText: (String) -> Unit, onChanged: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pings = remember { mutableStateMapOf<String, Int>() }
    var testing by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Profile?>(null) }
    var deleting by remember { mutableStateOf<Profile?>(null) }
    var creating by remember { mutableStateOf(false) }
    val locked = status == Status.CONNECTED || status == Status.CONNECTING
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val t = runCatching {
                ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { r -> r.readText().take(500_000) }
            }.getOrNull().orEmpty()
            if (t.isBlank()) Toast.makeText(ctx, "Couldn't read that file.", Toast.LENGTH_LONG).show() else onImportText(t)
        }
    }

    fun testAll() {
        if (testing || profiles.isEmpty()) return
        testing = true
        scope.launch {
            val res = profiles.toList().map { p -> async(Dispatchers.IO) { p.id to Pinger.tcp(p) } }.awaitAll()
            res.forEach { (id, ms) -> pings[id] = ms }
            testing = false
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Servers", fontWeight = FontWeight.Bold, fontSize = 24.sp)
                Text("${profiles.size} saved", color = WkMuted, fontSize = 12.sp)
            }
            OutlinedButton(onClick = { filePicker.launch("*/*") }) { Text("Import file") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onAdd) { Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Add") }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { testAll() }, enabled = !testing && profiles.isNotEmpty()) { Text(if (testing) "Testing…" else "Test all") }
            OutlinedButton(onClick = {
                val best = profiles.filter { !it.expired() && (pings[it.id] ?: -1) >= 0 }.minByOrNull { pings[it.id] ?: Int.MAX_VALUE }
                if (best != null) { onSelect(best.id); Toast.makeText(ctx, "Selected ${best.name} (${pings[best.id]} ms)", Toast.LENGTH_SHORT).show() }
                else Toast.makeText(ctx, "Tap Test all first.", Toast.LENGTH_SHORT).show()
            }, enabled = profiles.isNotEmpty()) { Text("Pick fastest") }
            if (profiles.any { it.sourceUrl.isNotBlank() }) OutlinedButton(onClick = {
                scope.launch {
                    val n = refreshLinks(profiles); onChanged()
                    Toast.makeText(ctx, if (n > 0) "Updated $n server(s)" else "Couldn't update. Check your internet.", Toast.LENGTH_LONG).show()
                }
            }) { Text("Update") }
            OutlinedButton(onClick = { creating = true }, enabled = profiles.isNotEmpty()) { Text("Create file") }
        }
        if (locked) Text("Disconnect to change the server.", color = WkWarn, fontSize = 12.sp, modifier = Modifier.padding(vertical = 4.dp))

        if (profiles.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Nothing here yet", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("Add a server to get started.", color = WkMuted, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
                    Button(onClick = onAdd) { Text("Add a server") }
                }
            }
        } else LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
            items(profiles, key = { it.id }) { p ->
                val sel = p.id == selectedId
                val shape = RoundedCornerShape(18.dp)
                var menu by remember { mutableStateOf(false) }
                Row(
                    Modifier.fillMaxWidth().clip(shape).background(WkCard)
                        .border(if (sel) 2.dp else 1.dp, if (sel) WkAccent else WkLine, shape)
                        .clickable(enabled = !locked) { onSelect(p.id) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(42.dp).clip(CircleShape).background(protoColor(p.proto).copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                        Text(p.proto.label.take(2).uppercase(), color = protoColor(p.proto), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(p.proto.label + " • " + p.detail(), color = WkMuted, fontSize = 12.sp, maxLines = 1)
                        p.expiryText()?.let { Text(it, color = if (p.expired()) WkRed else WkWarn, fontSize = 11.sp) }
                    }
                    val ms = pings[p.id]
                    if (ms != null) {
                        val (txt, c) = when {
                            ms == -2 -> "n/a" to WkMuted
                            ms < 0 -> "timeout" to WkRed
                            ms < 250 -> "$ms ms" to WkOk
                            else -> "$ms ms" to WkWarn
                        }
                        Text(txt, color = c, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, null, tint = WkMuted) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renaming = p })
                            DropdownMenuItem(text = { Text("Duplicate") }, onClick = {
                                menu = false
                                profiles.add(p.copy(id = UUID.randomUUID().toString(), name = p.name + " copy")); onChanged()
                            })
                            DropdownMenuItem(text = { Text("Delete", color = WkRed) }, onClick = { menu = false; deleting = p })
                        }
                    }
                }
            }
        }
    }

    if (creating) CreateFileDialog(profiles.toList()) { creating = false }
    renaming?.let { p ->
        RenameDialog(p, onClose = { renaming = null }) { n ->
            val i = profiles.indexOfFirst { it.id == p.id }
            if (i >= 0) { profiles[i] = p.copy(name = n); onChanged() }
        }
    }
    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null }, containerColor = WkCard, title = { Text("Delete server?") },
            text = { Text("\"${p.name}\" will be removed from this phone.", color = WkMuted) },
            confirmButton = { Button(onClick = { profiles.removeAll { it.id == p.id }; onChanged(); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }
        )
    }
}
