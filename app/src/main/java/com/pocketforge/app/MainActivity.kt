package com.pocketforge.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.lifecycleScope
import com.pocketforge.app.core.designsystem.PocketForgeTheme
import com.pocketforge.app.data.prefs.AppSettings
import com.pocketforge.app.data.prefs.SettingsStore
import com.pocketforge.app.ui.navigation.PfApp
import com.pocketforge.app.util.LocaleManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Single-activity Compose app.
 *  - attachBaseContext applies FA/EN before inflation (spec §3)
 *  - Compose layout direction follows the language: UI RTL in Persian while
 *    code/terminal surfaces locally force LTR (spec §4)
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var settingsStore: SettingsStore

    private val themeFlow = MutableStateFlow(AppSettings())
    val themeState: StateFlow<AppSettings> get() = themeFlow

    override fun attachBaseContext(newBase: Context) {
        val tag = LocaleManager.readLanguage(newBase)
        super.attachBaseContext(LocaleManager.wrap(newBase, tag))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        lifecycleScope.launch {
            settingsStore.settings.collect { themeFlow.value = it }
        }

        setContent {
            val settings by themeFlow.collectAsState()
            val rtl = LocaleManager.isFaActive(this)
            val direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr

            PocketForgeTheme(
                themeMode = settings.themeMode,
                accentName = settings.accent,
                fontScale = settings.fontSize / 15f,
                animations = settings.animationsLevel,
                glass = settings.glassEffect,
                haptics = settings.haptics,
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    PfApp(
                        languageTag = if (settings.language == AppSettings.Lang.SYSTEM.name) {
                            // FIX (crash): Configuration is not a system service —
                            // getSystemService(Configuration::class.java) always returned null
                            // and .locales threw NPE at first launch (language == SYSTEM).
                            // Read the locale the Activity actually resolves instead.
                            resources.configuration.locales.get(0)?.language ?: "en"
                        } else settings.language.lowercase(),
                        onLanguageChanged = { tag ->
                            lifecycleScope.launch {
                                settingsStore.update { it.copy(language = tag.uppercase()) }
                                LocaleManager.saveLanguage(this@MainActivity, tag)
                                recreate()
                            }
                        },
                    )
                }
            }
        }
    }

    fun recreateInPlace() = recreate()
}
