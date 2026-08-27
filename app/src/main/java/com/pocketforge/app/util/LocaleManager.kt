package com.pocketforge.app.util

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * Locale management (spec §3): FA / EN / SYSTEM.
 *
 * The choice is persisted in DataStore (SettingsStore). Because attachBaseContext
 * needs a synchronous answer before Compose exists, a tiny SharedPreferences
 * mirror is kept ONLY for the language tag and updated whenever the user changes
 * the language. This is a documented bootstrap detail, not the preference store.
 */
object LocaleManager {

    const val FA = "fa"
    const val EN = "en"
    const val SYSTEM = "system"
    private const val PREFS = "locale_bootstrap"
    private const val KEY = "lang_tag"

    fun saveLanguage(context: Context, tag: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, tag).apply()
    }

    fun readLanguage(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, SYSTEM) ?: SYSTEM

    /** Wraps [base] with the requested locale; "system" returns base untouched. */
    fun wrap(base: Context, languageTag: String): Context {
        if (languageTag == SYSTEM) return base
        val locale = Locale.forLanguageTag(languageTag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }

    fun isRtl(context: Context): Boolean =
        context.resources.configuration.layoutDirection == Configuration.SCREENLAYOUT_LAYOUTDIR_RTL ||
                (context.resources.configuration.locales.get(0)?.language in setOf(FA, "ar", "he", "ur"))

    fun isFaActive(context: Context): Boolean = readLanguage(context).let {
        if (it == SYSTEM) Locale.getDefault().language == FA else it == FA
    }
}
