package com.powereq.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.powereq.app.audio.Spectrum
import com.powereq.app.data.EqBand
import com.powereq.app.data.EqSettings
import com.powereq.app.data.EqStore
import com.powereq.app.data.GraphicLayout
import com.powereq.app.data.Limits
import com.powereq.app.data.PresetKind
import com.powereq.app.data.ReverbPresets
import com.powereq.app.dsp.Curve
import com.powereq.app.dsp.FilterType
import com.powereq.app.service.EqService
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

val FILTER_NAMES = listOf("Low Pass", "High Pass", "Band Pass", "Peaking Band", "Low Shelf", "High Shelf", "Band Pass (APO)")
val CHANNEL_NAMES = listOf("L+R", "L", "R")

@Composable
fun MainScreen(onPresets: () -> Unit, onDevices: () -> Unit, onSettings: () -> Unit) {
    val s by EqStore.settings.collectAsState()
    val spectrum by Spectrum.bars.collectAsState()
    val device by EqStore.activeDevice.collectAsState()
    val attached by EqService.attached.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var askName by remember { mutableStateOf(false) }
    var askReset by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // top bar
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { EqStore.update { it.copy(enabled = !it.enabled) } }) {
                Icon(Icons.Filled.PowerSettingsNew, "On/off", tint = if (s.enabled) MaterialTheme.colorScheme.primary else Color.Gray)
            }
            Column(Modifier.weight(1f).clickable(onClick = onPresets).padding(horizontal = 4.dp)) {
                Text(s.current.name + if (s.modified) " *" else "", fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val mode = if (s.current.parametric) "Parametric" else "Graphic · ${s.graphicFreqs().size} bands"
                val att = if (s.globalMode) "global" else "${attached.size} player(s)"
                Text("$mode · ${device.label} · $att", fontSize = 11.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = .6f), maxLines = 1)
            }
            IconButton(onClick = { askName = true }) { Icon(Icons.Filled.Save, "Save preset") }
            IconButton(onClick = { askReset = true }) { Icon(Icons.Filled.RestartAlt, "Reset gains") }
            IconButton(onClick = onDevices) { Icon(Icons.Filled.Headphones, "Devices") }
            IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, "Settings") }
        }

        ResponseGraph(
            s, spectrum, selected, onSelect = { if (it >= 0) selected = it },
            onMoveBand = { i, f, g -> EqStore.editCurrent { p -> p.copy(bands = p.bands.mapIndexed { j, b -> if (j == i) b.copy(freq = f, gainDb = g) else b }) } },
            modifier = Modifier.fillMaxWidth().height(190.dp).padding(horizontal = 8.dp),
        )

        TabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {
            listOf("Equalizer", "Volume", "Reverb").forEachIndexed { i, t ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                0 -> EqTab(s, selected) { selected = it }
                1 -> VolumeTab(s)
                else -> ReverbTab(s)
            }
        }
    }

    if (askName) NameDialog("Save preset", s.current.name.let { n -> if (EqStore.saved.value.any { it.id == s.current.id && it.kind == PresetKind.USER }) n else "$n (my)" },
        onDismiss = { askName = false }) { EqStore.saveCurrentAs(it); askName = false }
    if (askReset) AlertDialog(
        onDismissRequest = { askReset = false },
        title = { Text("Reset gains?") },
        text = { Text("Band gains, bass, treble and preamp of \"${s.current.name}\" go back to 0 dB.") },
        confirmButton = { TextButton(onClick = { EqStore.resetGains(); askReset = false }) { Text("Reset") } },
        dismissButton = { TextButton(onClick = { askReset = false }) { Text("Cancel") } },
    )
}

@Composable
private fun EqTab(s: EqSettings, selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Knob("Bass", s.current.bassDb, 0f, Limits.BASS_MAX_DB, "%.1f dB".format(s.current.bassDb),
                { v -> EqStore.editCurrent { it.copy(bassDb = v) } }, enabled = s.toneEnabled)
            Knob("Treble", s.current.trebleDb, 0f, Limits.TREBLE_MAX_DB, "%.1f dB".format(s.current.trebleDb),
                { v -> EqStore.editCurrent { it.copy(trebleDb = v) } }, enabled = s.toneEnabled)
            Knob("Preamp", s.current.preampDb, -15f, 15f, "%+.1f dB".format(s.current.preampDb),
                { v -> EqStore.editCurrent { it.copy(preampDb = v) } }, default = 0f)
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ToggleButton("Equ", s.eqEnabled, { EqStore.update { it.copy(eqEnabled = !it.eqEnabled) } })
            ToggleButton("Tone", s.toneEnabled, { EqStore.update { it.copy(toneEnabled = !it.toneEnabled) } })
            ToggleButton("Limit", s.limiterEnabled, { EqStore.update { it.copy(limiterEnabled = !it.limiterEnabled) } })
            ToggleButton("Compr", s.compressorEnabled, { EqStore.update { it.copy(compressorEnabled = !it.compressorEnabled) } })
            ToggleButton("Global", s.globalMode, { EqStore.update { it.copy(globalMode = !it.globalMode) } })
            ToggleButton("Vis", s.visualizer, { EqStore.update { it.copy(visualizer = !it.visualizer) } })
            ToggleButton(if (s.current.parametric) "Parametric" else "Graphic", s.current.parametric, { toggleMode(s) })
        }
        if (s.current.parametric) ParametricEditor(s, selected, onSelect) else GraphicSliders(s)
        Spacer(Modifier.height(16.dp))
    }
}

/** Switch the working preset between graphic and parametric, keeping the sound as close as possible. */
private fun toggleMode(s: EqSettings) {
    val layout = s.graphicFreqs()
    if (s.current.parametric) {
        val freqs = layout.map { it.toDouble() }.toDoubleArray()
        val curve = Curve.curveDb(s.copy(toneEnabled = false), freqs, 0)
        EqStore.editCurrent { it.copy(parametric = false, graphicFreqs = layout, graphicGains = curve.map { v -> v.toFloat().coerceIn(-15f, 15f) }, bands = emptyList()) }
    } else {
        val q = GraphicLayout.qFor(layout)
        val gains = GraphicLayout.gainsOn(s.current, layout)
        EqStore.editCurrent { p ->
            p.copy(parametric = true, bands = layout.mapIndexed { i, f -> EqBand(FilterType.BAND_PASS, f.roundToInt(), q, gains[i]) })
        }
    }
}

@Composable
private fun GraphicSliders(s: EqSettings) {
    val layout = s.graphicFreqs()
    val gains = GraphicLayout.gainsOn(s.current, layout)
    val w = if (layout.size <= 10) 34.dp else 30.dp
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.SpaceEvenly) {
        layout.forEachIndexed { i, f ->
            BandSlider(gains[i], Limits.GAIN_DB, fmtHz(f), fmtDb(gains[i], s.labels),
                { v -> EqStore.setGraphicGain(i, (v * 10).roundToInt() / 10f) }, width = w, enabled = s.eqEnabled)
        }
    }
}

private fun logSlider(v: Float, min: Float, max: Float) = (ln(v / min) / ln(max / min)).coerceIn(0f, 1f)
private fun fromLog(t: Float, min: Float, max: Float) = (min * exp(ln(max / min) * t))

@Composable
private fun ParametricEditor(s: EqSettings, selected: Int, onSelect: (Int) -> Unit) {
    val bands = s.current.bands
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        bands.forEachIndexed { i, b -> ToggleButton("${i + 1}: ${fmtHz(b.freq.toFloat())}", i == selected, { onSelect(i) }) }
        if (bands.size < Limits.MAX_PARAM_BANDS) IconButton(onClick = {
            EqStore.editCurrent { it.copy(bands = it.bands + EqBand(freq = 1000)) }
            onSelect(bands.size)
        }) { Icon(Icons.Filled.Add, "Add band") }
    }
    val i = selected
    if (i !in bands.indices) {
        Text("Add a band with + or tap a point on the graph.", fontSize = 13.sp, modifier = Modifier.padding(8.dp))
        return
    }
    val b = bands[i]
    fun edit(t: (EqBand) -> EqBand) = EqStore.editCurrent { p -> p.copy(bands = p.bands.mapIndexed { j, x -> if (j == i) t(x).clamped() else x }) }
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp)).padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Band ${i + 1}", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Switch(checked = b.enabled, onCheckedChange = { v -> edit { it.copy(enabled = v) } })
            IconButton(onClick = {
                EqStore.editCurrent { p -> p.copy(bands = p.bands.filterIndexed { j, _ -> j != i }) }
                onSelect((i - 1).coerceAtLeast(0))
            }) { Icon(Icons.Filled.Delete, "Delete band") }
        }
        var typeMenu by remember { mutableStateOf(false) }
        Box {
            ToggleButton("Type: ${FILTER_NAMES[b.type]}", false, { typeMenu = true })
            DropdownMenu(expanded = typeMenu, onDismissRequest = { typeMenu = false }) {
                FILTER_NAMES.forEachIndexed { t, n -> DropdownMenuItem(text = { Text(n) }, onClick = { edit { it.copy(type = t) }; typeMenu = false }) }
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CHANNEL_NAMES.forEachIndexed { c, n -> ToggleButton(n, b.channels == c, { edit { it.copy(channels = c) } }) }
        }
        SliderRow("Frequency", logSlider(b.freq.toFloat(), 10f, 24000f), 0f..1f, "${b.freq} Hz",
            { t -> edit { it.copy(freq = fromLog(t, 10f, 24000f).roundToInt()) } })
        SliderRow("Gain", b.gainDb, -Limits.GAIN_DB..Limits.GAIN_DB, "%+.1f dB".format(b.gainDb),
            { v -> edit { it.copy(gainDb = (v * 10).roundToInt() / 10f) } })
        SliderRow("Q", logSlider(b.q, Limits.Q_MIN, Limits.Q_MAX), 0f..1f, "%.2f".format(b.q),
            { t -> edit { it.copy(q = (fromLog(t, Limits.Q_MIN, Limits.Q_MAX) * 100).roundToInt() / 100f) } })
    }
}

@Composable
private fun VolumeTab(s: EqSettings) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Section("Preamp & balance") {
            SliderRow("Preamp", s.current.preampDb, -15f..15f, "%+.1f dB".format(s.current.preampDb),
                { v -> EqStore.editCurrent { it.copy(preampDb = (v * 10).roundToInt() / 10f) } })
            val bal = s.balance
            SliderRow("Balance", bal, -1f..1f, when { bal < -0.01f -> "L ${(-bal * 100).roundToInt()}%"; bal > 0.01f -> "R ${(bal * 100).roundToInt()}%"; else -> "Center" },
                { v -> EqStore.update { it.copy(balance = if (kotlin.math.abs(v) < 0.03f) 0f else v) } })
        }
        Section("Limiter", s.limiterEnabled, { v -> EqStore.update { it.copy(limiterEnabled = v) } }) {
            SliderRow("Threshold", s.limiterThresholdDb, -30f..0f, "%.1f dB".format(s.limiterThresholdDb),
                { v -> EqStore.update { it.copy(limiterThresholdDb = v) } }, enabled = s.limiterEnabled)
            SliderRow("Release", s.limiterReleaseMs, 1f..500f, "${s.limiterReleaseMs.roundToInt()} ms",
                { v -> EqStore.update { it.copy(limiterReleaseMs = v) } }, enabled = s.limiterEnabled)
        }
        val e = s.compressorEnabled
        Section("Compressor", e, { v -> EqStore.update { it.copy(compressorEnabled = v) } }) {
            SubTitle("Dynamics")
            SliderRow("Threshold", s.comprThresholdDb, -90f..0f, "%.1f dB".format(s.comprThresholdDb), { v -> EqStore.update { it.copy(comprThresholdDb = v) } }, enabled = e)
            SliderRow("Ratio", s.comprRatio, 1f..10f, "%.1f:1".format(s.comprRatio), { v -> EqStore.update { it.copy(comprRatio = v) } }, enabled = e)
            SliderRow("Attack", s.comprAttackMs, 1f..120f, "%.1f ms".format(s.comprAttackMs), { v -> EqStore.update { it.copy(comprAttackMs = v) } }, enabled = e)
            SliderRow("Release", s.comprReleaseMs, 1f..500f, "${s.comprReleaseMs.roundToInt()} ms", { v -> EqStore.update { it.copy(comprReleaseMs = v) } }, enabled = e)
            SliderRow("Knee", s.comprKneeDb, 0f..20f, "%.1f dB".format(s.comprKneeDb), { v -> EqStore.update { it.copy(comprKneeDb = v) } }, enabled = e)
            SubTitle("Gate & expander")
            SliderRow("Expand Ratio", s.comprExpandRatio, 1f..10f, "%.1f:1".format(s.comprExpandRatio), { v -> EqStore.update { it.copy(comprExpandRatio = v) } }, enabled = e)
            SliderRow("Noise Gate", s.comprNoiseGateDb, -90f..0f, "%.0f dB".format(s.comprNoiseGateDb), { v -> EqStore.update { it.copy(comprNoiseGateDb = v) } }, enabled = e)
            SubTitle("Gain")
            SliderRow("Pre-gain", s.comprPreGainDb, 0f..45f, "%.1f dB".format(s.comprPreGainDb), { v -> EqStore.update { it.copy(comprPreGainDb = v) } }, enabled = e)
            SliderRow("Gain", s.comprMakeupDb, 0f..45f, "%.1f dB".format(s.comprMakeupDb), { v -> EqStore.update { it.copy(comprMakeupDb = v) } }, enabled = e)
            SliderRow("Frequency", s.comprFreqHz, 20f..20000f, "${s.comprFreqHz.roundToInt()} Hz", { v -> EqStore.update { it.copy(comprFreqHz = v.roundToInt().toFloat()) } }, enabled = e)
            TextButtonRow { EqStore.update { it.copy(comprThresholdDb = -50f, comprRatio = 8.7f, comprAttackMs = 2.5f, comprReleaseMs = 17f, comprKneeDb = 4f,
                comprMakeupDb = 35f, comprExpandRatio = 1f, comprNoiseGateDb = -90f, comprPreGainDb = 0f, comprFreqHz = 20000f) } }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ReverbTab(s: EqSettings) {
    val r = s.reverb
    fun set(t: (com.powereq.app.data.ReverbParams) -> com.powereq.app.data.ReverbParams) = EqStore.update { it.copy(reverb = t(it.reverb), reverbPreset = -1) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        SwitchRow("Reverb", s.reverbEnabled) { v -> EqStore.update { it.copy(reverbEnabled = v) } }
        SectionTitle("Reverb presets")
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ReverbPresets.list.forEachIndexed { i, (n, p) -> ToggleButton(n, s.reverbPreset == i, { EqStore.update { it.copy(reverbPreset = i, reverb = p) } }) }
            if (s.reverbPreset < 0) ToggleButton("Custom", true, {})
        }
        val e = s.reverbEnabled
        SliderRow("Size", r.size, 0f..1f, "${(r.size * 100).roundToInt()}%", { v -> set { it.copy(size = v) } }, enabled = e)
        SliderRow("Damp", r.damp, 0f..1f, "${(r.damp * 100).roundToInt()}%", { v -> set { it.copy(damp = v) } }, enabled = e)
        SliderRow("Fade", r.fade, 0f..1f, "${(r.fade * 100).roundToInt()}%", { v -> set { it.copy(fade = v) } }, enabled = e)
        SliderRow("Filter", r.filter, 0f..1f, "${(r.filter * 100).roundToInt()}%", { v -> set { it.copy(filter = v) } }, enabled = e)
        SliderRow("Mix", r.mix, 0f..1f, "${(r.mix * 100).roundToInt()}%", { v -> set { it.copy(mix = v) } }, enabled = e)
        SliderRow("Pre-Delay", r.preDelayMs, 0f..300f, "${r.preDelayMs.roundToInt()} ms", { v -> set { it.copy(preDelayMs = v) } }, enabled = e)
        SliderRow("Pre-Delay Mix", r.preDelayMix, 0f..1f, "${(r.preDelayMix * 100).roundToInt()}%", { v -> set { it.copy(preDelayMix = v) } }, enabled = e)
        Text("Reverb uses the phone's built-in reverb effect; some phones don't support it per player.",
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = .6f), modifier = Modifier.padding(vertical = 8.dp))
    }
}

@Composable
private fun TextButtonRow(onRestore: () -> Unit) {
    TextButton(onClick = onRestore) { Text("Restore defaults") }
}

@Composable
fun SwitchRow(label: String, checked: Boolean, sub: String? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 14.sp)
            if (sub != null) Text(sub, fontSize = 11.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = .6f))
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
        confirmButton = { TextButton(onClick = { if (name.isNotBlank()) onOk(name.trim()) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
