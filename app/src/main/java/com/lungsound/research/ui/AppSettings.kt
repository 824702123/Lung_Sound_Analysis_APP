package com.lungsound.research.ui

import android.content.Context
import android.content.res.Configuration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppLanguage(val tag: String) {
    ZH("zh"),
    EN("en"),
}

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

fun ThemeMode.isDark(systemDark: Boolean): Boolean = when (this) {
    ThemeMode.SYSTEM -> systemDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

data class AppSettings(
    val language: AppLanguage = AppLanguage.ZH,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("lung_app_settings", Context.MODE_PRIVATE)
    private val systemDark = (context.resources.configuration.uiMode and
        Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    private val _settings = MutableStateFlow(
        AppSettings(
            language = runCatching {
                AppLanguage.valueOf(prefs.getString(KEY_LANGUAGE, AppLanguage.ZH.name)!!)
            }.getOrDefault(AppLanguage.ZH),
            themeMode = readThemeMode(),
        ),
    )
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun setLanguage(language: AppLanguage) {
        prefs.edit().putString(KEY_LANGUAGE, language.name).apply()
        _settings.value = _settings.value.copy(language = language)
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit()
            .putString(KEY_THEME_MODE, mode.name)
            .remove(KEY_LEGACY_DARK)
            .apply()
        _settings.value = _settings.value.copy(themeMode = mode)
    }

    private fun readThemeMode(): ThemeMode {
        prefs.getString(KEY_THEME_MODE, null)?.let { saved ->
            runCatching { ThemeMode.valueOf(saved) }.getOrNull()?.let { return it }
        }
        // Migrate the old boolean preference from earlier builds.
        if (prefs.contains(KEY_LEGACY_DARK)) {
            return if (prefs.getBoolean(KEY_LEGACY_DARK, systemDark)) {
                ThemeMode.DARK
            } else {
                ThemeMode.LIGHT
            }
        }
        return ThemeMode.SYSTEM
    }

    private companion object {
        const val KEY_LANGUAGE = "language"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_LEGACY_DARK = "dark_theme"
    }
}
