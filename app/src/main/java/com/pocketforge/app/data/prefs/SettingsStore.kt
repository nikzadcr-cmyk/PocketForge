package com.pocketforge.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Appearance + behavior settings (spec §34–35). */
data class AppSettings(
    val themeMode: String = ThemeMode.SYSTEM.name,       // DARK / LIGHT / SYSTEM
    val accent: String = "purple",
    val language: String = Lang.SYSTEM.name,             // FA / EN / SYSTEM
    val fontSize: Float = 15f,
    val editorFontSize: Float = 14f,
    val terminalFontSize: Float = 13f,
    val animationsLevel: String = "normal",              // off / reduced / normal
    val glassEffect: Boolean = true,
    val haptics: Boolean = true,
    val editorWordWrap: Boolean = false,
    val editorAutoIndent: Boolean = true,
    val editorAutocompleteBrackets: Boolean = true,
    val agentAutoAllowRead: Boolean = true,
    val terminalDefaultCols: Int = 80,
    val gitUserName: String = "PocketForge User",
    val gitUserEmail: String = "user@pocketforge.local",
    val onboardingDone: Boolean = false,
    val developerMode: Boolean = false,
) {
    enum class ThemeMode { DARK, LIGHT, SYSTEM }
    enum class Lang { FA, EN, SYSTEM }
}

@Singleton
class SettingsStore @Inject constructor(@ApplicationContext private val context: Context) {

    private object Keys {
        val themeMode = stringPreferencesKey("theme_mode")
        val accent = stringPreferencesKey("accent")
        val language = stringPreferencesKey("language")
        val fontSize = floatPreferencesKey("font_size")
        val editorFontSize = floatPreferencesKey("editor_font_size")
        val terminalFontSize = floatPreferencesKey("terminal_font_size")
        val animations = stringPreferencesKey("animations_level")
        val glass = booleanPreferencesKey("glass_effect")
        val haptics = booleanPreferencesKey("haptics")
        val wordWrap = booleanPreferencesKey("editor_word_wrap")
        val autoIndent = booleanPreferencesKey("editor_auto_indent")
        val autoBrackets = booleanPreferencesKey("editor_auto_brackets")
        val agentAutoRead = booleanPreferencesKey("agent_auto_allow_read")
        val gitName = stringPreferencesKey("git_user_name")
        val gitEmail = stringPreferencesKey("git_user_email")
        val onboarding = booleanPreferencesKey("onboarding_done")
        val devMode = booleanPreferencesKey("developer_mode")
    }

    val settings: Flow<AppSettings> = context.dataStore.data
        // Corruption guard (e.g. killed mid-write on aggressive OEM builds):
        // fall back to defaults instead of crash-looping at startup.
        .catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }
        .map { p ->
        AppSettings(
            themeMode = p[Keys.themeMode] ?: AppSettings.ThemeMode.SYSTEM.name,
            accent = p[Keys.accent] ?: "purple",
            language = p[Keys.language] ?: AppSettings.Lang.SYSTEM.name,
            fontSize = p[Keys.fontSize] ?: 15f,
            editorFontSize = p[Keys.editorFontSize] ?: 14f,
            terminalFontSize = p[Keys.terminalFontSize] ?: 13f,
            animationsLevel = p[Keys.animations] ?: "normal",
            glassEffect = p[Keys.glass] ?: true,
            haptics = p[Keys.haptics] ?: true,
            editorWordWrap = p[Keys.wordWrap] ?: false,
            editorAutoIndent = p[Keys.autoIndent] ?: true,
            editorAutocompleteBrackets = p[Keys.autoBrackets] ?: true,
            agentAutoAllowRead = p[Keys.agentAutoRead] ?: true,
            gitUserName = p[Keys.gitName] ?: "PocketForge User",
            gitUserEmail = p[Keys.gitEmail] ?: "user@pocketforge.local",
            onboardingDone = p[Keys.onboarding] ?: false,
            developerMode = p[Keys.devMode] ?: false,
        )
    }

    /** Synchronous read used ONLY for locale bootstrap in attachBaseContext. */
    fun languageBlocking(): AppSettings.Lang = runBlocking {
        val raw = settings.first().language
        try { AppSettings.Lang.valueOf(raw) } catch (_: Exception) { AppSettings.Lang.SYSTEM }
    }

    suspend fun update(transform: suspend (AppSettings) -> AppSettings) {
        val current = settings.first()
        val next = transform(current)
        context.dataStore.edit { p ->
            p[Keys.themeMode] = next.themeMode
            p[Keys.accent] = next.accent
            p[Keys.language] = next.language
            p[Keys.fontSize] = next.fontSize
            p[Keys.editorFontSize] = next.editorFontSize
            p[Keys.terminalFontSize] = next.terminalFontSize
            p[Keys.animations] = next.animationsLevel
            p[Keys.glass] = next.glassEffect
            p[Keys.haptics] = next.haptics
            p[Keys.wordWrap] = next.editorWordWrap
            p[Keys.autoIndent] = next.editorAutoIndent
            p[Keys.autoBrackets] = next.editorAutocompleteBrackets
            p[Keys.agentAutoRead] = next.agentAutoAllowRead
            p[Keys.gitName] = next.gitUserName
            p[Keys.gitEmail] = next.gitUserEmail
            p[Keys.onboarding] = next.onboardingDone
            p[Keys.devMode] = next.developerMode
        }
    }

    suspend fun setOnboardingDone() = update { it.copy(onboardingDone = true) }
}
