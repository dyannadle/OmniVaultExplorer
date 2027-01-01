package com.omnivault.explorer.core

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppThemeMode(val label: String, val subtitle: String) {
    SLATE("Slate Dark", "Deep navy dashboard theme"),
    AMOLED("AMOLED Black", "Pure #000000 battery-saving dark"),
    OCEAN("Ocean Midnight", "Deep indigo with electric aqua & rose accents"),
    EMERALD("Cyber Emerald", "Carbon dark with neon emerald & amber accents"),
    LIGHT_YOU("Light Material You", "Dynamic light colors (Android 12+)")
}

enum class TvModeSetting(val label: String) {
    AUTO("Auto (TVs only)"),
    ON("Always TV Mode"),
    OFF("Phone / Tablet")
}

class AppSettingsStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("omnivault_settings", Context.MODE_PRIVATE)

    private val _themeMode = MutableStateFlow(readTheme())
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    private val _tvModeSetting = MutableStateFlow(readTvMode())
    val tvModeSetting: StateFlow<TvModeSetting> = _tvModeSetting.asStateFlow()

    private val _manualTvActive = MutableStateFlow(isTelevisionHardware() && readTvMode() != TvModeSetting.OFF || readTvMode() == TvModeSetting.ON)
    val tvModeActive: StateFlow<Boolean> = _manualTvActive.asStateFlow()

    fun isTelevisionHardware(): Boolean {
        return try {
            val uiMode = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
            uiMode?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
                context.packageManager.hasSystemFeature("android.software.leanback")
        } catch (_: Throwable) {
            false
        }
    }

    private fun readTheme(): AppThemeMode {
        val raw = prefs.getString("theme_mode", AppThemeMode.SLATE.name)
        return AppThemeMode.entries.firstOrNull { it.name == raw } ?: AppThemeMode.SLATE
    }

    private fun readTvMode(): TvModeSetting {
        val raw = prefs.getString("tv_mode", TvModeSetting.AUTO.name)
        return TvModeSetting.entries.firstOrNull { it.name == raw } ?: TvModeSetting.AUTO
    }

    fun setThemeMode(mode: AppThemeMode) {
        prefs.edit().putString("theme_mode", mode.name).apply()
        _themeMode.value = mode
    }

    fun setTvModeSetting(setting: TvModeSetting) {
        prefs.edit().putString("tv_mode", setting.name).apply()
        _tvModeSetting.value = setting
        _manualTvActive.value = when (setting) {
            TvModeSetting.ON -> true
            TvModeSetting.OFF -> false
            TvModeSetting.AUTO -> isTelevisionHardware()
        }
    }
}
