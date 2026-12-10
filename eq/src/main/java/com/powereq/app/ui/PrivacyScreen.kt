package com.powereq.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// shortcut: same text as docs/privacy.html (the Play listing's URL); edit both together.
private val PRIVACY = listOf(
    "Summary" to "Power EQ does not collect, store on any server, or share any personal data. The app has no internet permission, no accounts, no ads and no analytics or crash-reporting SDKs. Everything it does happens on your device.",
    "Microphone / audio permission (RECORD_AUDIO)" to "Android requires the \"record audio\" permission for the Visualizer API, which Power EQ uses to draw the live spectrum on the frequency response graph. The app reads the level of the music that is playing, only while the visualizer is on, and only to draw the bars on screen. It never records, saves or sends audio, and it does not use the microphone. You can deny this permission; the equalizer works the same, without the spectrum display.",
    "Bluetooth permission (BLUETOOTH_CONNECT)" to "Used only to read the name and address of the connected Bluetooth audio device, so a preset can be assigned to that device and loaded automatically. They stay on your device.",
    "Data stored on your device" to "Your settings, presets and device-to-preset assignments are stored in the app's private storage on your device. Files you import (AutoEq presets) or export (preset backups, ParametricEQ.txt) are read from or written to the location you choose through Android's file picker. If Android device backup is on, the app's settings may be included in your Google backup under your own account, as with any app; Power EQ itself never receives them.",
    "Sharing" to "Power EQ does not share any data with third parties.",
    "Children" to "The app does not collect data from anyone, including children.",
    "Changes" to "If this policy changes, the new version will be published with the app and at nutthawutkongsopa.github.io/power-eq-android/privacy.html with a new date.",
    "Contact" to "Questions: open an issue at github.com/nutthawutkongsopa/power-eq-android/issues.",
)

@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopBar("Privacy policy", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Text("Last updated: December 10, 2026", fontSize = 12.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = .6f))
            PRIVACY.forEach { (title, body) ->
                SectionTitle(title)
                Text(body, fontSize = 14.sp, lineHeight = 20.sp)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
