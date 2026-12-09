package com.powereq.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Accents = listOf(
    "Cyan" to Color(0xFF22C3E6),
    "Orange" to Color(0xFFFF8A3D),
    "Lime" to Color(0xFF9CDB3C),
    "Magenta" to Color(0xFFE64FB8),
    "Gold" to Color(0xFFE6C13C),
    "Red" to Color(0xFFE6503C),
)

@Composable
fun PowerEqTheme(theme: Int, accent: Int, content: @Composable () -> Unit) {
    val dark = when (theme) { 1 -> true; 2 -> false; else -> isSystemInDarkTheme() }
    val a = Accents[accent.coerceIn(0, Accents.size - 1)].second
    val scheme = if (dark) darkColorScheme(
        primary = a, secondary = Color(0xFFFF8A3D), background = Color(0xFF07090B), surface = Color(0xFF101418),
        surfaceVariant = Color(0xFF1A2026), onPrimary = Color.Black, onBackground = Color(0xFFE8ECEF), onSurface = Color(0xFFE8ECEF),
    ) else lightColorScheme(
        primary = a, secondary = Color(0xFFE0701F), background = Color(0xFFF3F5F7), surface = Color.White,
        surfaceVariant = Color(0xFFE3E8EC), onPrimary = Color.Black,
    )
    MaterialTheme(colorScheme = scheme, content = content)
}
