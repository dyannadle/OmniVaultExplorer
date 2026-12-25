package com.omnivault.explorer.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgDeep = Color(0xFF070D1A)
val SurfaceCard = Color(0xFF111C33)
val SurfaceElevated = Color(0xFF162440)
val BorderSubtle = Color(0xFF243658)
val AccentCyan = Color(0xFF38BDF8)
val AccentBlue = Color(0xFF0EA5E9)
val AccentGreen = Color(0xFF34D399)
val AccentAmber = Color(0xFFFBBF24)
val AccentRose = Color(0xFFFB7185)
val AccentViolet = Color(0xFFA78BFA)
val TextPrimary = Color(0xFFF1F5F9)
val TextSecondary = Color(0xFF94A3B8)

private val OmniDarkScheme = darkColorScheme(
    primary = AccentCyan,
    onPrimary = Color(0xFF051324),
    primaryContainer = Color(0xFF0C3554),
    onPrimaryContainer = TextPrimary,
    secondary = AccentGreen,
    onSecondary = Color(0xFF052018),
    background = BgDeep,
    onBackground = TextPrimary,
    surface = SurfaceCard,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = BorderSubtle,
    error = AccentRose,
    onError = Color(0xFF2B0710)
)

@Composable
fun OmniVaultTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = OmniDarkScheme,
        content = content
    )
}
