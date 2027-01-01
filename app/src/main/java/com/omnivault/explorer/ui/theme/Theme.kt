package com.omnivault.explorer.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.omnivault.explorer.core.AppThemeMode

/**
 * Reactive palette tokens backed by Compose MutableState so switching between
 * Slate Dark, AMOLED Black, and Light Material You updates every screen live
 * without breaking existing token imports.
 */
var BgDeep by mutableStateOf(Color(0xFF070D1A))
    private set
var SurfaceCard by mutableStateOf(Color(0xFF111C33))
    private set
var SurfaceElevated by mutableStateOf(Color(0xFF162440))
    private set
var BorderSubtle by mutableStateOf(Color(0xFF243658))
    private set
var AccentCyan by mutableStateOf(Color(0xFF38BDF8))
    private set
var AccentBlue by mutableStateOf(Color(0xFF0EA5E9))
    private set
var AccentGreen by mutableStateOf(Color(0xFF34D399))
    private set
var AccentAmber by mutableStateOf(Color(0xFFFBBF24))
    private set
var AccentRose by mutableStateOf(Color(0xFFFB7185))
    private set
var AccentViolet by mutableStateOf(Color(0xFFA78BFA))
    private set
var TextPrimary by mutableStateOf(Color(0xFFF1F5F9))
    private set
var TextSecondary by mutableStateOf(Color(0xFF94A3B8))
    private set

private fun applySlateTokens() {
    BgDeep = Color(0xFF070D1A)
    SurfaceCard = Color(0xFF111C33)
    SurfaceElevated = Color(0xFF162440)
    BorderSubtle = Color(0xFF243658)
    AccentCyan = Color(0xFF38BDF8)
    AccentBlue = Color(0xFF0EA5E9)
    AccentGreen = Color(0xFF34D399)
    AccentAmber = Color(0xFFFBBF24)
    AccentRose = Color(0xFFFB7185)
    AccentViolet = Color(0xFFA78BFA)
    TextPrimary = Color(0xFFF1F5F9)
    TextSecondary = Color(0xFF94A3B8)
}

private fun applyAmoledTokens() {
    BgDeep = Color(0xFF000000)
    SurfaceCard = Color(0xFF0A0F1A)
    SurfaceElevated = Color(0xFF131B2E)
    BorderSubtle = Color(0xFF1F2A44)
    AccentCyan = Color(0xFF38BDF8)
    AccentBlue = Color(0xFF0EA5E9)
    AccentGreen = Color(0xFF34D399)
    AccentAmber = Color(0xFFFBBF24)
    AccentRose = Color(0xFFFB7185)
    AccentViolet = Color(0xFFA78BFA)
    TextPrimary = Color(0xFFFFFFFF)
    TextSecondary = Color(0xFF94A3B8)
}

private fun applyLightTokens(primary: Color = Color(0xFF0284C7), bg: Color = Color(0xFFF1F5F9), card: Color = Color(0xFFFFFFFF)) {
    BgDeep = bg
    SurfaceCard = card
    SurfaceElevated = Color(0xFFE2E8F0)
    BorderSubtle = Color(0xFFCBD5E1)
    AccentCyan = primary
    AccentBlue = Color(0xFF0369A1)
    AccentGreen = Color(0xFF059669)
    AccentAmber = Color(0xFFD97706)
    AccentRose = Color(0xFFE11D48)
    AccentViolet = Color(0xFF7C3AED)
    TextPrimary = Color(0xFF0F172A)
    TextSecondary = Color(0xFF475569)
}

private fun applyOceanTokens() {
    BgDeep = Color(0xFF040B1C)
    SurfaceCard = Color(0xFF0B1633)
    SurfaceElevated = Color(0xFF13244D)
    BorderSubtle = Color(0xFF1E3A6E)
    AccentCyan = Color(0xFF22D3EE)
    AccentBlue = Color(0xFF38BDF8)
    AccentGreen = Color(0xFF2DD4BF)
    AccentAmber = Color(0xFFFCD34D)
    AccentRose = Color(0xFFF472B6)
    AccentViolet = Color(0xFF818CF8)
    TextPrimary = Color(0xFFF0F9FF)
    TextSecondary = Color(0xFF93C5FD)
}

private fun applyEmeraldTokens() {
    BgDeep = Color(0xFF060E0C)
    SurfaceCard = Color(0xFF0E1D18)
    SurfaceElevated = Color(0xFF152B23)
    BorderSubtle = Color(0xFF1F4235)
    AccentCyan = Color(0xFF34D399)
    AccentBlue = Color(0xFF10B981)
    AccentGreen = Color(0xFF6EE7B7)
    AccentAmber = Color(0xFFFBBF24)
    AccentRose = Color(0xFFFB7185)
    AccentViolet = Color(0xFFC084FC)
    TextPrimary = Color(0xFFECFDF5)
    TextSecondary = Color(0xFF86EFAC)
}

@Composable
fun OmniVaultTheme(
    mode: AppThemeMode = AppThemeMode.SLATE,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when (mode) {
        AppThemeMode.SLATE -> {
            applySlateTokens()
            darkColorScheme(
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
        }
        AppThemeMode.AMOLED -> {
            applyAmoledTokens()
            darkColorScheme(
                primary = AccentCyan,
                onPrimary = Color(0xFF000000),
                primaryContainer = Color(0xFF07253B),
                onPrimaryContainer = TextPrimary,
                secondary = AccentGreen,
                onSecondary = Color(0xFF000000),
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
        }
        AppThemeMode.OCEAN -> {
            applyOceanTokens()
            darkColorScheme(
                primary = AccentCyan,
                onPrimary = Color(0xFF04101D),
                primaryContainer = Color(0xFF0E3A5F),
                onPrimaryContainer = TextPrimary,
                secondary = AccentGreen,
                onSecondary = Color(0xFF041D1A),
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
        }
        AppThemeMode.EMERALD -> {
            applyEmeraldTokens()
            darkColorScheme(
                primary = AccentCyan,
                onPrimary = Color(0xFF03140E),
                primaryContainer = Color(0xFF144030),
                onPrimaryContainer = TextPrimary,
                secondary = AccentAmber,
                onSecondary = Color(0xFF1F1600),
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
        }
        AppThemeMode.LIGHT_YOU -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val dyn = dynamicLightColorScheme(context)
                applyLightTokens(primary = dyn.primary, bg = dyn.background, card = dyn.surface)
                dyn
            } else {
                applyLightTokens()
                lightColorScheme(
                    primary = AccentCyan,
                    onPrimary = Color.White,
                    primaryContainer = Color(0xFFE0F2FE),
                    onPrimaryContainer = Color(0xFF0C4A6E),
                    secondary = AccentGreen,
                    onSecondary = Color.White,
                    background = BgDeep,
                    onBackground = TextPrimary,
                    surface = SurfaceCard,
                    onSurface = TextPrimary,
                    surfaceVariant = SurfaceElevated,
                    onSurfaceVariant = TextSecondary,
                    outline = BorderSubtle,
                    error = AccentRose,
                    onError = Color.White
                )
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
