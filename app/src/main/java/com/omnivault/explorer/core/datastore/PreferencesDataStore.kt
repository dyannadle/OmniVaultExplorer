package com.omnivault.explorer.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.omnivault.explorer.core.AppThemeMode
import com.omnivault.explorer.core.TvModeSetting
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.omniVaultDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "omnivault_preferences"
)

data class UserPreferences(
    val themeMode: AppThemeMode = AppThemeMode.SLATE,
    val tvModeSetting: TvModeSetting = TvModeSetting.AUTO,
    val onboardingCompleted: Boolean = false,
    val showHiddenDefault: Boolean = false,
    val homeShowRecents: Boolean = true,
    val homeShowFavorites: Boolean = true,
    val homeShowSuggestedTools: Boolean = true
)

@Singleton
class PreferencesDataStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val TV_MODE = stringPreferencesKey("tv_mode")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val SHOW_HIDDEN = booleanPreferencesKey("show_hidden_default")
        val HOME_RECENTS = booleanPreferencesKey("home_show_recents")
        val HOME_FAVORITES = booleanPreferencesKey("home_show_favorites")
        val HOME_TOOLS = booleanPreferencesKey("home_show_tools")
    }

    val preferences: Flow<UserPreferences> = context.omniVaultDataStore.data.map { prefs ->
        val themeRaw = prefs[Keys.THEME_MODE]
        val tvRaw = prefs[Keys.TV_MODE]
        UserPreferences(
            themeMode = AppThemeMode.entries.firstOrNull { it.name == themeRaw } ?: AppThemeMode.SLATE,
            tvModeSetting = TvModeSetting.entries.firstOrNull { it.name == tvRaw } ?: TvModeSetting.AUTO,
            onboardingCompleted = prefs[Keys.ONBOARDING_DONE] ?: false,
            showHiddenDefault = prefs[Keys.SHOW_HIDDEN] ?: false,
            homeShowRecents = prefs[Keys.HOME_RECENTS] ?: true,
            homeShowFavorites = prefs[Keys.HOME_FAVORITES] ?: true,
            homeShowSuggestedTools = prefs[Keys.HOME_TOOLS] ?: true
        )
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.omniVaultDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setTvModeSetting(setting: TvModeSetting) {
        context.omniVaultDataStore.edit { it[Keys.TV_MODE] = setting.name }
    }

    suspend fun setOnboardingCompleted(done: Boolean) {
        context.omniVaultDataStore.edit { it[Keys.ONBOARDING_DONE] = done }
    }

    suspend fun setShowHiddenDefault(show: Boolean) {
        context.omniVaultDataStore.edit { it[Keys.SHOW_HIDDEN] = show }
    }

    suspend fun setHomeDashboardCards(recents: Boolean, favorites: Boolean, tools: Boolean) {
        context.omniVaultDataStore.edit {
            it[Keys.HOME_RECENTS] = recents
            it[Keys.HOME_FAVORITES] = favorites
            it[Keys.HOME_TOOLS] = tools
        }
    }
}
