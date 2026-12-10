package com.powereq.app

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.powereq.app.data.EqStore
import com.powereq.app.service.EqService
import com.powereq.app.ui.DevicesScreen
import com.powereq.app.ui.MainScreen
import com.powereq.app.ui.PowerEqTheme
import com.powereq.app.ui.PresetsScreen
import com.powereq.app.ui.PrivacyScreen
import com.powereq.app.ui.SettingsScreen

class PowerEqApp : Application() {
    override fun onCreate() {
        super.onCreate()
        EqStore.init(this)
    }
}

class MainActivity : ComponentActivity() {
    private val askPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        EqStore.update { it } // re-evaluate visualizer permission in the service
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        EqStore.init(this)
        val wanted = buildList {
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            if (Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_CONNECT)
        }.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isNotEmpty()) askPermissions.launch(wanted.toTypedArray())
        EqService.start(this)

        setContent {
            val s by EqStore.settings.collectAsState()
            PowerEqTheme(s.theme, s.accent) {
                var screen by rememberSaveable { mutableStateOf("main") }
                BackHandler(enabled = screen != "main") { screen = if (screen == "privacy") "settings" else "main" }
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.safeDrawingPadding()) {
                        when (screen) {
                            "presets" -> PresetsScreen { screen = "main" }
                            "devices" -> DevicesScreen { screen = "main" }
                            "settings" -> SettingsScreen(onBack = { screen = "main" }, onPrivacy = { screen = "privacy" })
                            "privacy" -> PrivacyScreen { screen = "settings" }
                            else -> MainScreen(
                                onPresets = { screen = "presets" },
                                onDevices = { screen = "devices" },
                                onSettings = { screen = "settings" },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Visualizer needs microphone-level permission to read the output mix.
        if (EqStore.settings.value.visualizer &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) askPermissions.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
    }
}
