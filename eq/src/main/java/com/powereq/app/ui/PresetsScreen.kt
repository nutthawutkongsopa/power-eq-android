package com.powereq.app.ui

import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.powereq.app.data.EqStore
import com.powereq.app.data.Preset
import com.powereq.app.data.PresetIo
import com.powereq.app.data.PresetKind

@Composable
fun TopBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        actions()
    }
}

private fun displayName(ctx: android.content.Context, uri: Uri): String {
    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) return c.getString(0) ?: "Imported"
    }
    return uri.lastPathSegment ?: "Imported"
}

@Composable
fun PresetsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val s by EqStore.settings.collectAsState()
    val saved by EqStore.saved.collectAsState()
    val bindings by EqStore.bindings.collectAsState()
    val all = remember(saved) { EqStore.allPresets() }
    // Filters as in the original: groups user / built-in / AutoEq, types graphic / parametric.
    var fUser by remember { mutableStateOf(true) }
    var fBuilt by remember { mutableStateOf(true) }
    var fAuto by remember { mutableStateOf(true) }
    var fGraphic by remember { mutableStateOf(true) }
    var fParam by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<Preset?>(null) }
    var saveAs by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }

    fun toast(t: String) = Toast.makeText(ctx, t, Toast.LENGTH_LONG).show()

    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val name = displayName(ctx, uri)
        runCatching {
            ctx.contentResolver.openInputStream(uri)!!.use { input ->
                when {
                    name.endsWith(".zip", true) -> {
                        val list = PresetIo.parseAutoEqZip(input)
                        toast("Imported parametric presets: ${EqStore.addPresets(list)}")
                    }
                    name.endsWith(".json", true) -> {
                        val list = PresetIo.importJson(input.readBytes().toString(Charsets.UTF_8))
                        toast("Imported presets: ${EqStore.addPresets(list, overwriteSameName = false)}")
                    }
                    else -> {
                        val base = name.substringBeforeLast('.').removeSuffix(" ParametricEQ").removeSuffix(" GraphicEQ")
                        val p = PresetIo.parseText(input.readBytes().toString(Charsets.UTF_8), base)
                        if (p == null) toast("No filters found in $name") else { EqStore.addPresets(listOf(p)); EqStore.selectPreset(p); toast("Imported ${p.name}") }
                    }
                }
            }
        }.onFailure { toast("Import failed: ${it.message}") }
    }
    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            ctx.contentResolver.openOutputStream(uri)!!.use { it.write(PresetIo.exportJson(EqStore.saved.value.filter { p -> p.kind == PresetKind.USER }).toByteArray()) }
            toast("Exported Eq presets")
        }.onFailure { toast("Export failed: ${it.message}") }
    }
    val exportApo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { it.write(PresetIo.toApoText(s.current).toByteArray()) } }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopBar("Presets", onBack) {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Save current as…") }, onClick = { menu = false; saveAs = true })
                    DropdownMenuItem(text = { Text("New parametric preset") }, onClick = { menu = false; EqStore.newParametric("Parametric ${saved.size + 1}"); onBack() })
                    DropdownMenuItem(text = { Text("Import (AutoEq zip / .txt / .json)") }, onClick = { menu = false; importFile.launch(arrayOf("*/*")) })
                    DropdownMenuItem(text = { Text("Export user presets (.json)") }, onClick = { menu = false; exportFile.launch("powereq-presets.json") })
                    if (s.current.parametric) DropdownMenuItem(text = { Text("Export current as ParametricEQ.txt") },
                        onClick = { menu = false; exportApo.launch("${s.current.name} ParametricEQ.txt") })
                    DropdownMenuItem(text = { Text("Delete all AutoEq presets") }, onClick = { menu = false; EqStore.deleteAllAutoEq() })
                }
            }
        }
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp), singleLine = true, placeholder = { Text("Search") })
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ToggleButton("User", fUser, { fUser = !fUser })
            ToggleButton("Built-in", fBuilt, { fBuilt = !fBuilt })
            ToggleButton("AutoEq", fAuto, { fAuto = !fAuto })
            ToggleButton("Graphic", fGraphic, { fGraphic = !fGraphic })
            ToggleButton("Parametric", fParam, { fParam = !fParam })
        }
        val shown = all.filter { p ->
            (when (p.kind) { PresetKind.USER -> fUser; PresetKind.BUILT_IN -> fBuilt; else -> fAuto }) &&
                (if (p.parametric) fParam else fGraphic) &&
                (query.isBlank() || p.name.contains(query, ignoreCase = true))
        }
        LazyColumn(Modifier.weight(1f)) {
            items(shown, key = { it.id }) { p ->
                PresetRow(p, p.id == s.presetId, bindings.filterValues { it == p.id }.keys,
                    onClick = { EqStore.selectPreset(p); onBack() },
                    onRename = { renaming = p })
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            }
        }
    }
    renaming?.let { p -> NameDialog("Rename", p.name, { renaming = null }) { EqStore.rename(p, it); renaming = null } }
    if (saveAs) NameDialog("Save preset", s.current.name, { saveAs = false }) { EqStore.saveCurrentAs(it); saveAs = false }
}

@Composable
private fun PresetRow(p: Preset, active: Boolean, boundTo: Set<String>, onClick: () -> Unit, onRename: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(p.name, fontSize = 15.sp, color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
            val kind = when (p.kind) { PresetKind.USER -> "User"; PresetKind.BUILT_IN -> "Built-in"; else -> "AutoEq" }
            val type = if (p.parametric) "Parametric · ${p.bands.size} bands" else "Graphic"
            val bound = if (boundTo.isEmpty()) "" else " · assigned: " + boundTo.joinToString { deviceKeyLabel(it) }
            Text("$kind · $type$bound", fontSize = 11.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = .6f))
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Preset actions") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                val dev = EqStore.activeDevice.value
                DropdownMenuItem(text = { Text("Assign to ${dev.label}") }, onClick = { menu = false; EqStore.bind(dev.key, p.id) })
                listOf("speaker", "wired", "usb", "bt").forEach { k ->
                    DropdownMenuItem(text = { Text("Assign to ${deviceKeyLabel(k)}") }, onClick = { menu = false; EqStore.bind(k, p.id) })
                }
                DropdownMenuItem(text = { Text("Duplicate") }, onClick = { menu = false; EqStore.duplicate(p) })
                if (p.kind != PresetKind.BUILT_IN) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; EqStore.delete(p) })
                }
            }
        }
    }
}

fun deviceKeyLabel(k: String): String = when {
    k == "speaker" -> "Speaker"
    k == "wired" -> "Wired headphones"
    k == "usb" -> "USB audio"
    k == "bt" -> "Any Bluetooth"
    k.startsWith("bt:") -> "Bluetooth " + k.removePrefix("bt:")
    else -> k
}
