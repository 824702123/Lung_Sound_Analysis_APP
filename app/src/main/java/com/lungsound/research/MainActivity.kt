package com.lungsound.research

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lungsound.research.ui.AppLanguage
import com.lungsound.research.ui.LungApp
import com.lungsound.research.ui.LocalAppLanguage
import com.lungsound.research.ui.MainViewModel
import com.lungsound.research.ui.SettingsStore
import com.lungsound.research.ui.ThemeMode
import com.lungsound.research.ui.isDark
import com.lungsound.research.ui.theme.LungTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private lateinit var settingsStore: SettingsStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settingsStore = SettingsStore(applicationContext)
        enableEdgeToEdge()
        if (BuildConfig.DEBUG) {
            if (intent.getBooleanExtra("open_settings", false)) {
                viewModel.navigate(com.lungsound.research.ui.Screen.SETTINGS)
            }
            if (intent.getBooleanExtra("open_connect", false)) {
                viewModel.navigate(com.lungsound.research.ui.Screen.CONNECT)
            }
            if (intent.getBooleanExtra("open_projects", false)) {
                viewModel.openProjects()
            }
            intent.getStringExtra("create_project")?.let { name ->
                viewModel.createProject(name)
            }
            intent.getStringExtra("open_project")?.let { name ->
                viewModel.openProjectForHistory(name)
            }
            intent.getStringExtra("simulate_audio")?.let { path ->
                viewModel.startSimulatedProjectAnalysis(path)
            }
            if (intent.getBooleanExtra("open_models", false)) {
                viewModel.navigate(com.lungsound.research.ui.Screen.MODELS)
            }
            if (intent.getBooleanExtra("open_availability", false)) {
                viewModel.navigate(com.lungsound.research.ui.Screen.AVAILABILITY)
            }
            if (intent.getBooleanExtra("open_language", false)) {
                viewModel.navigate(com.lungsound.research.ui.Screen.LANGUAGE)
            }
            if (intent.getBooleanExtra("open_display", false)) {
                viewModel.navigate(com.lungsound.research.ui.Screen.DISPLAY_MODE)
            }
            if (intent.getBooleanExtra("open_experiment", false)) {
                viewModel.openExperiment(
                    autoStart = intent.getBooleanExtra("auto_start_experiment", false),
                )
            }
            if (intent.getBooleanExtra("open_notice", false)) {
                viewModel.navigate(com.lungsound.research.ui.Screen.NOTICE)
            }
            intent.getStringExtra("language")?.let { value ->
                runCatching {
                    settingsStore.setLanguage(AppLanguage.valueOf(value.uppercase()))
                }
            }
            intent.getStringExtra("theme_mode")?.let { value ->
                runCatching {
                    settingsStore.setThemeMode(ThemeMode.valueOf(value.uppercase()))
                }
            }
            if (intent.hasExtra("dark_theme")) {
                settingsStore.setThemeMode(
                    if (intent.getBooleanExtra("dark_theme", false)) ThemeMode.DARK else ThemeMode.LIGHT,
                )
            }
        }
        setContent {
            val settings by settingsStore.settings.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val darkTheme = settings.themeMode.isDark(systemDark)
            LungTheme(darkTheme = darkTheme) {
                CompositionLocalProvider(LocalAppLanguage provides settings.language) {
                    SideEffect {
                        WindowCompat.getInsetsController(window, window.decorView).apply {
                            isAppearanceLightStatusBars = !darkTheme
                            isAppearanceLightNavigationBars = !darkTheme
                        }
                    }
                    LungApp(
                        viewModel = viewModel,
                        settings = settings,
                        darkTheme = darkTheme,
                        onLanguageChange = settingsStore::setLanguage,
                        onThemeModeChange = settingsStore::setThemeMode,
                    )
                }
            }
        }
    }
}
