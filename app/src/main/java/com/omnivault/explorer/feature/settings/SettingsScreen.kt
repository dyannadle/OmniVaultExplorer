package com.omnivault.explorer.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.hilt.navigation.compose.hiltViewModel
import com.omnivault.explorer.BuildConfig
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.AppThemeMode
import com.omnivault.explorer.core.TvModeSetting
import com.omnivault.explorer.core.datastore.PreferencesDataStore
import com.omnivault.explorer.core.datastore.UserPreferences
import com.omnivault.explorer.ui.theme.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val prefs: PreferencesDataStore
) : ViewModel() {
    val state: StateFlow<UserPreferences> = prefs.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    fun setTheme(mode: AppThemeMode) {
        OmniVaultApp.instance.settingsStore.setThemeMode(mode)
        viewModelScope.launch { prefs.setThemeMode(mode) }
    }

    fun setTvMode(setting: TvModeSetting) {
        OmniVaultApp.instance.settingsStore.setTvModeSetting(setting)
        viewModelScope.launch { prefs.setTvModeSetting(setting) }
    }

    fun setHomeCards(recents: Boolean, favorites: Boolean, tools: Boolean) {
        viewModelScope.launch { prefs.setHomeDashboardCards(recents, favorites, tools) }
    }

    fun setShowHiddenDefault(show: Boolean) {
        viewModelScope.launch { prefs.setShowHiddenDefault(show) }
    }

    fun resetOnboarding(onDone: () -> Unit) {
        viewModelScope.launch {
            prefs.setOnboardingCompleted(false)
            onDone()
        }
    }
}

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onReplayOnboarding: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val prefs by viewModel.state.collectAsState()
    val liveTheme by OmniVaultApp.instance.settingsStore.themeMode.collectAsState()
    val liveTvMode by OmniVaultApp.instance.settingsStore.tvModeSetting.collectAsState()

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(BgDeep),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextPrimary)
                }
                Text("Settings & Customization", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            }
        }

        item {
            SettingsCard("Appearance (DataStore Backed)") {
                AppThemeMode.entries.forEach { mode ->
                    val selected = liveTheme == mode
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) AccentCyan.copy(alpha = 0.16f) else BgDeep,
                        border = BorderStroke(1.dp, if (selected) AccentCyan else BorderSubtle),
                        modifier = Modifier.fillMaxWidth().clickable { viewModel.setTheme(mode) }
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text(mode.label, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = if (selected) AccentCyan else TextPrimary)
                                Text(mode.subtitle, fontSize = 10.sp, color = TextSecondary)
                            }
                            if (selected) Icon(Icons.Default.CheckCircle, null, tint = AccentCyan)
                        }
                    }
                }
            }
        }

        item {
            SettingsCard("Home Dashboard Cards") {
                ToggleRow("Show Recent Files", prefs.homeShowRecents) {
                    viewModel.setHomeCards(it, prefs.homeShowFavorites, prefs.homeShowSuggestedTools)
                }
                ToggleRow("Show Favorites & Bookmarks", prefs.homeShowFavorites) {
                    viewModel.setHomeCards(prefs.homeShowRecents, it, prefs.homeShowSuggestedTools)
                }
                ToggleRow("Show Suggested Tools", prefs.homeShowSuggestedTools) {
                    viewModel.setHomeCards(prefs.homeShowRecents, prefs.homeShowFavorites, it)
                }
            }
        }

        item {
            SettingsCard("Explorer & Display") {
                ToggleRow("Show hidden files by default", prefs.showHiddenDefault) {
                    viewModel.setShowHiddenDefault(it)
                }
                Text("Android TV Leanback Mode", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TvModeSetting.entries.forEach { setting ->
                        FilterChip(
                            selected = liveTvMode == setting,
                            onClick = { viewModel.setTvMode(setting) },
                            label = { Text(setting.label.substringBefore(" "), fontSize = 11.sp) }
                        )
                    }
                }
            }
        }

        item {
            SettingsCard("About & Privacy") {
                Text("Version: ${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})", fontSize = 12.sp, color = TextPrimary)
                Text("Architecture: Clean Architecture + MVVM (Hilt, Room, DataStore, Navigation Compose, WorkManager)", fontSize = 11.sp, color = TextSecondary)
                Text("Privacy: Offline-first. Zero telemetry, zero hardcoded secrets, vault contents excluded from dashboard & indexing.", fontSize = 11.sp, color = TextSecondary)
                OutlinedButton(onClick = { viewModel.resetOnboarding(onReplayOnboarding) }) {
                    Text("Replay Onboarding & Permissions")
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = AccentCyan)
            HorizontalDivider(color = BorderSubtle)
            content()
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 12.sp, color = TextPrimary)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
