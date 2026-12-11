package com.powereq.app.ui

import androidx.compose.foundation.background
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.powereq.app.data.EqStore
import com.powereq.app.data.Limits
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(onBack: () -> Unit, onPrivacy: () -> Unit) {
    val s by EqStore.settings.collectAsState()
    var toneDialog by remember { mutableStateOf(false) }
    if (toneDialog) ToneDialog(s) { toneDialog = false }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopBar("Settings", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            SectionTitle("Graphic equalizer bands")
            Text("Number of bands", fontSize = 13.sp)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Limits.GRAPHIC_BAND_COUNTS.forEachIndexed { i, n ->
                    ToggleButton(Limits.GRAPHIC_BAND_LABELS[i], !s.customBands && s.graphicBandCount == n, { EqStore.update { it.copy(graphicBandCount = n, customBands = false) } })
                }
            }
            SwitchRow("Enable custom bands", s.customBands, "Set your own number of bands and frequency range") { v -> EqStore.update { it.copy(customBands = v) } }
            if (s.customBands) {
                SliderRow("Custom number of bands", s.customBandsNum.toFloat(), 5f..32f, "${s.customBandsNum}",
                    { v -> EqStore.update { it.copy(customBandsNum = v.roundToInt()) } }, steps = 26)
                SliderRow("First frequency", s.customFirstHz.toFloat(), 5f..200f, "${s.customFirstHz} Hz",
                    { v -> EqStore.update { it.copy(customFirstHz = v.roundToInt()) } })
                SliderRow("Last frequency", s.customLastHz.toFloat(), 14000f..20000f, "${s.customLastHz / 1000f} kHz",
                    { v -> EqStore.update { it.copy(customLastHz = ((v / 500).roundToInt() * 500)) } }, steps = 11)
            }
            Text("Graphic bands overlap", fontSize = 13.sp)
            OverlapPicker(s.graphicOverlap) { v -> EqStore.update { it.copy(graphicOverlap = v) } }
            Text("Parametric bands overlap", fontSize = 13.sp)
            OverlapPicker(s.parametricOverlap) { v -> EqStore.update { it.copy(parametricOverlap = v) } }
            Text("Envelope: band gains follow one smooth curve, overlapping bands don't spike. Cascade: bands add up. AutoEq parametric presets always use Cascade.",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = .6f))

            SectionTitle("Tone")
            Column(Modifier.fillMaxWidth().clickable { toneDialog = true }.padding(vertical = 8.dp)) {
                Text("Bass & treble filters", fontSize = 14.sp)
                Text("Bass ${s.bassFreq.roundToInt()} Hz · Q %.2f   Treble ${s.trebleFreq.roundToInt()} Hz · Q %.2f".format(s.bassQ, s.trebleQ),
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = .6f))
            }

            SectionTitle("Engine")
            SwitchRow("Increased accuracy", s.increasedAccuracy, "Uses more bands to improve frequency-response accuracy") { v -> EqStore.update { it.copy(increasedAccuracy = v) } }
            SliderRow("Block size", s.blockSizeMs, 0f..40f, if (s.blockSizeMs < 1f) "Auto" else "%.0f ms".format(s.blockSizeMs), { v -> EqStore.update { it.copy(blockSizeMs = v.roundToInt().toFloat()) } })
            Text("Larger block increases frequency resolution, but also CPU usage and latency. Reduce if audio skips.",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = .6f))
            SwitchRow("Smooth equalizer/tone gains", s.smoothGains, "Reduce gains near maximum volume to avoid overloading") { v -> EqStore.update { it.copy(smoothGains = v) } }
            SwitchRow("Global mode", s.globalMode, "Attach to the whole audio output instead of each player") { v -> EqStore.update { it.copy(globalMode = v) } }
            SwitchRow("Autosave user presets", s.autosave, "Changes are written to the selected user preset immediately") { v -> EqStore.update { it.copy(autosave = v) } }
            SwitchRow("Suggest AutoEq presets", s.suggestAutoEq, "For the connected Bluetooth/USB device") { v -> EqStore.update { it.copy(suggestAutoEq = v) } }
            TextButton(onClick = { EqStore.resetDismissed() }) { Text("Reset the disabled AutoEq suggestions") }

            SectionTitle("Look")
            Text("Band value labels", fontSize = 13.sp)
            Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Hidden", "dB", "%").forEachIndexed { i, n -> ToggleButton(n, s.labels == i, { EqStore.update { it.copy(labels = i) } }) }
            }
            Text("Theme", fontSize = 13.sp)
            Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("System", "Dark", "Light").forEachIndexed { i, n -> ToggleButton(n, s.theme == i, { EqStore.update { it.copy(theme = i) } }) }
            }
            Text("Accent colour", fontSize = 13.sp)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Accents.forEachIndexed { i, (n, _) -> ToggleButton(n, s.accent == i, { EqStore.update { it.copy(accent = i) } }) }
            }
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onPrivacy) { Text("Privacy policy") }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun OverlapPicker(value: Int, onChange: (Int) -> Unit) {
    Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("Envelope", "Cascade").forEachIndexed { i, n -> ToggleButton(n, value == i, { onChange(i) }) }
    }
}

@Composable
private fun ToneDialog(s: com.powereq.app.data.EqSettings, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tone") },
        text = {
            Column {
                SliderRow("Bass frequency", s.bassFreq, Limits.BASS_FREQ_MIN..Limits.BASS_FREQ_MAX, "${s.bassFreq.roundToInt()} Hz",
                    { v -> EqStore.update { it.copy(bassFreq = v.roundToInt().toFloat()) } })
                SliderRow("Bass Q", s.bassQ, Limits.TONE_Q_MIN..Limits.TONE_Q_MAX, "%.2f".format(s.bassQ), { v -> EqStore.update { it.copy(bassQ = v) } })
                SliderRow("Treble frequency", s.trebleFreq, Limits.TREBLE_FREQ_MIN..Limits.TREBLE_FREQ_MAX, "${s.trebleFreq.roundToInt()} Hz",
                    { v -> EqStore.update { it.copy(trebleFreq = (v / 100).roundToInt() * 100f) } })
                SliderRow("Treble Q", s.trebleQ, Limits.TONE_Q_MIN..Limits.TONE_Q_MAX, "%.2f".format(s.trebleQ), { v -> EqStore.update { it.copy(trebleQ = v) } })
            }
        },
        dismissButton = {
            TextButton(onClick = {
                EqStore.update { it.copy(bassFreq = Limits.BASS_FREQ_DEF, bassQ = Limits.BASS_Q_DEF, trebleFreq = Limits.TREBLE_FREQ_DEF, trebleQ = Limits.TREBLE_Q_DEF) }
            }) { Text("Restore defaults") }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
