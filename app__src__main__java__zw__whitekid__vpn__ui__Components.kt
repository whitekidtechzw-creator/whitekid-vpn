package zw.whitekid.vpn.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import zw.whitekid.vpn.data.AppLog
import zw.whitekid.vpn.data.Clock
import zw.whitekid.vpn.data.Profile
import zw.whitekid.vpn.data.Store
import zw.whitekid.vpn.vpn.Status

const val TELEGRAM = "https://t.me/whitekidtechzw"

fun open(c: Context, url: String) =
    c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

fun fmtDur(s: Long): String = "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)

fun bytes(b: Long): String = when {
    b >= 1L shl 30 -> "%.2f GB".format(b / 1073741824.0)
    b >= 1L shl 20 -> "%.1f MB".format(b / 1048576.0)
    b >= 1L shl 10 -> "%.0f KB".format(b / 1024.0)
    else -> "$b B"
}

fun Profile.detail(): String =
    if (locked) "Locked config" else "$host:$port" + if (sni.isNotBlank()) " • SNI $sni" else ""

fun Profile.expiryText(): String? {
    if (expires <= 0) return null
    val left = expires - Clock.now()
    return when {
        left <= 0 -> "Expired"
        left < 3_600_000 -> "Expires in ${left / 60_000} min"
        left < 86_400_000 -> "Expires in ${left / 3_600_000} h"
        else -> "Expires in ${left / 86_400_000} d"
    }
}

fun copyToClipboard(ctx: Context, label: String, text: String) {
    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show()
}

// ---------------------------------------------------------------------------------------------------- building blocks
@Composable
fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, outline: Color = WkLine, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val base = modifier.fillMaxWidth().clip(shape).background(WkCard).border(1.dp, outline, shape)
    Column(if (onClick != null) base.clickable(onClick = onClick).padding(16.dp) else base.padding(16.dp), content = content)
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), color = WkMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp,
        modifier = modifier.padding(start = 4.dp, top = 18.dp, bottom = 8.dp))
}

@Composable
fun ToggleRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontWeight = FontWeight.Medium)
            if (sub.isNotEmpty()) Text(sub, color = WkMuted, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Switch(checked, onChange)
    }
}

/** A switch bound to a stored setting. */
@Composable
fun StoreToggle(title: String, sub: String, get: () -> Boolean, set: (Boolean) -> Unit) {
    var v by remember { mutableStateOf(get()) }
    ToggleRow(title, sub, v) { v = it; set(it) }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier.clip(shape).background(if (selected) WkAccent.copy(alpha = 0.18f) else WkCard2)
            .border(1.dp, if (selected) WkAccent else WkLine, shape).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) { Text(text, color = if (selected) WkAccent else WkText, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
}

@Composable
fun ChipRow(options: List<String>, selected: Int, onPick: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, label -> Chip(label, i == selected) { onPick(i) } }
    }
}

@Composable
fun Stat(label: String, value: String, sub: String, modifier: Modifier = Modifier, tint: Color = WkText) {
    val shape = RoundedCornerShape(16.dp)
    Column(modifier.clip(shape).background(WkCard).border(1.dp, WkLine, shape).padding(14.dp)) {
        Text(label, color = WkMuted, fontSize = 11.sp, letterSpacing = 1.sp)
        Text(value, color = tint, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp))
        if (sub.isNotEmpty()) Text(sub, color = WkMuted, fontSize = 12.sp)
    }
}

@Composable
fun Dot(color: Color, size: Dp = 8.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

fun statusColor(s: Status): Color = when (s) {
    Status.CONNECTED -> WkOk
    Status.CONNECTING -> WkWarn
    Status.ERROR -> WkRed
    Status.IDLE -> WkAccent
}

// ---------------------------------------------------------------------------------------------------- power button
@Composable
fun PowerButton(status: Status, onClick: () -> Unit) {
    val inf = rememberInfiniteTransition(label = "power")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(1300, easing = LinearEasing)), label = "spin")
    val pulse by inf.animateFloat(0.90f, 1f, infiniteRepeatable(tween(1700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
    val col by animateColorAsState(statusColor(status), tween(450), label = "powerColor")
    Box(Modifier.size(240.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = center
            val r = size.minDimension / 2f
            val ring = if (status == Status.CONNECTED) pulse else 1f
            drawCircle(col.copy(alpha = 0.08f), r * ring)
            drawCircle(col.copy(alpha = 0.16f), r * 0.86f)
            drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.40f), WkCard), center = c, radius = r * 0.70f), r * 0.70f)
            drawCircle(col, r * 0.70f, style = Stroke(3.dp.toPx()))
            if (status == Status.CONNECTING) {
                drawArc(col, spin, 110f, false, topLeft = Offset(c.x - r * 0.86f, c.y - r * 0.86f),
                    size = Size(r * 1.72f, r * 1.72f), style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
            }
            val g = r * 0.25f
            drawArc(col, -50f, 280f, false, topLeft = Offset(c.x - g, c.y - g), size = Size(g * 2, g * 2),
                style = Stroke(6.dp.toPx(), cap = StrokeCap.Round))
            drawLine(col, Offset(c.x, c.y - g * 1.2f), Offset(c.x, c.y - g * 0.1f), strokeWidth = 6.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}

/** Live speed of the last 60 seconds, drawn as a filled line. */
@Composable
fun SpeedGraph(values: List<Long>, modifier: Modifier = Modifier) {
    val col = WkAccent
    Canvas(modifier.fillMaxWidth().height(56.dp)) {
        if (values.size < 2) return@Canvas
        val max = (values.maxOrNull() ?: 1L).coerceAtLeast(2048L).toFloat()
        val stepX = size.width / 59f
        val line = Path()
        val fill = Path()
        val firstX = size.width - (values.size - 1) * stepX
        fill.moveTo(firstX, size.height)
        values.forEachIndexed { i, v ->
            val x = size.width - (values.size - 1 - i) * stepX
            val y = size.height - (v / max) * (size.height - 4.dp.toPx()) - 2.dp.toPx()
            if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
            fill.lineTo(x, y)
        }
        fill.lineTo(size.width, size.height); fill.close()
        drawPath(fill, col.copy(alpha = 0.16f))
        drawPath(line, col, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
    }
}

// ---------------------------------------------------------------------------------------------------- dialogs
@Composable
fun LogsDialog(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val lines by AppLog.lines.collectAsState()
    AlertDialog(
        onDismissRequest = onClose, containerColor = WkCard, title = { Text("Connection logs") },
        text = {
            if (lines.isEmpty()) Text("No logs yet. Connect to a server and the steps will show up here.", color = WkMuted)
            else LazyColumn(Modifier.heightIn(max = 380.dp)) {
                items(lines.asReversed()) {
                    Text(it, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp,
                        color = if (it.contains("ERROR")) WkRed else WkText, modifier = Modifier.padding(vertical = 2.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
        dismissButton = {
            Row {
                TextButton(onClick = { copyToClipboard(ctx, "Whitekid logs", AppLog.text()) }) { Text("Copy") }
                TextButton(onClick = {
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, AppLog.text()), "Share logs"))
                }) { Text("Share") }
                TextButton(onClick = { AppLog.clear() }) { Text("Clear") }
            }
        }
    )
}

@Composable
fun AppPicker(onClose: () -> Unit) {
    val ctx = LocalContext.current
    var apps by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var chosen by remember { mutableStateOf(Store.bypassApps) }
    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            pm.getInstalledApplications(0).filter { pm.getLaunchIntentForPackage(it.packageName) != null && it.packageName != ctx.packageName }
                .map { it.loadLabel(pm).toString() to it.packageName }.sortedBy { it.first.lowercase() }
        }
    }
    AlertDialog(onDismissRequest = onClose, containerColor = WkCard,
        title = { Text(if (Store.splitOnly) "Apps that use the VPN" else "Apps that skip the VPN") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(apps, key = { it.second }) { (label, pkg) ->
                    Row(Modifier.fillMaxWidth().clickable { chosen = if (pkg in chosen) chosen - pkg else chosen + pkg },
                        verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(pkg in chosen, { chosen = if (it) chosen + pkg else chosen - pkg }); Text(label, maxLines = 1)
                    }
                }
            }
        },
        confirmButton = { Button({ Store.bypassApps = chosen; onClose() }) { Text("Done") } })
}

@Composable
fun PasswordDialog(p: Profile, onClose: () -> Unit, onOk: () -> Unit) {
    var pw by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose, containerColor = WkCard, title = { Text("Password required") },
        text = {
            Column {
                Text("${p.name} is protected by a password.", color = WkMuted, fontSize = 13.sp)
                OutlinedTextField(pw, { pw = it; err = "" }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    label = { Text("Password") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                if (err.isNotEmpty()) Text(err, color = WkRed, fontSize = 12.sp)
            }
        },
        confirmButton = { Button(onClick = { if (Store.sha256(pw) == p.passwordHash) onOk() else err = "Wrong password." }) { Text("Unlock") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } }
    )
}

@Composable
fun RenameDialog(p: Profile, onClose: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(p.name) }
    AlertDialog(
        onDismissRequest = onClose, containerColor = WkCard, title = { Text("Rename server") },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { Button(onClick = { if (name.isNotBlank()) onSave(name.trim()); onClose() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } }
    )
}
