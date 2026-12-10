package com.powereq.app.ui

import android.content.Context
import android.media.AudioManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.powereq.app.audio.DeviceWatcher
import com.powereq.app.data.EqStore
import com.powereq.app.data.PresetKind

/** Per-output presets: the bound preset loads automatically when that output becomes active. */
@Composable
fun DevicesScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val bindings by EqStore.bindings.collectAsState()
    val active by EqStore.activeDevice.collectAsState()
    val dismissed by EqStore.dismissedSuggestions.collectAsState()
    val s by EqStore.settings.collectAsState()
    val connected = remember(active) {
        DeviceWatcher.outputs(ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager)
    }
    val keys = (listOf("speaker", "wired", "usb", "bt") + connected.map { it.key } + bindings.keys).distinct()

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopBar("Devices", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            Text("Now playing through: ${active.label}", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))

            // AutoEq suggestion for the connected headphones
            if (s.suggestAutoEq && active.key != "speaker" && active.key !in dismissed) {
                val sugg = EqStore.autoEqSuggestions(active.label)
                if (sugg.isNotEmpty()) {
                    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp)).padding(10.dp)) {
                        Text("AutoEq presets for ${active.label}", fontWeight = FontWeight.Bold)
                        sugg.forEach { p ->
                            TextButton(onClick = { EqStore.bind(active.key, p.id); EqStore.selectPreset(p) }) { Text(p.name) }
                        }
                        TextButton(onClick = { EqStore.dismissSuggestion(active.key) }) { Text("Don't suggest presets for this device") }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }

            keys.forEach { k -> DeviceRow(k, connected.firstOrNull { it.key == k }?.label ?: deviceKeyLabel(k), k == active.key, bindings[k]) }
            Spacer(Modifier.height(12.dp))
            Text("A preset assigned to \"Any Bluetooth\" is used for Bluetooth devices without their own preset.",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = .6f))
        }
    }
}

@Composable
private fun DeviceRow(key: String, label: String, active: Boolean, presetId: Long?) {
    var menu by remember { mutableStateOf(false) }
    val preset = presetId?.let { EqStore.findPreset(it) }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 15.sp, color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground)
            Text(preset?.name ?: "No preset assigned", fontSize = 12.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = .6f))
        }
        TextButton(onClick = { menu = true }) { Text("Change") }
    }
    if (menu) {
        // Dialog + LazyColumn: a DropdownMenu with thousands of AutoEq entries overflowed and hid user presets.
        val presets = remember { EqStore.allPresets().sortedBy { it.kind != PresetKind.USER } }
        AlertDialog(
            onDismissRequest = { menu = false },
            title = { Text("Preset for $label") },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    item { PickRow("None") { menu = false; EqStore.bind(key, null) } }
                    items(presets, key = { it.id }) { p ->
                        PickRow(p.name, p.id == presetId) { menu = false; EqStore.bind(key, p.id); if (active) EqStore.selectPreset(p) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { menu = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PickRow(name: String, selected: Boolean = false, onClick: () -> Unit) =
    Text(name, Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), fontSize = 15.sp,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
