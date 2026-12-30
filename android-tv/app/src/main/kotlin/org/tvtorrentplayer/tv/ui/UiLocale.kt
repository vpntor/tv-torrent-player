package org.tvtorrentplayer.tv.ui

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

object UiLocale {
    private const val PREFS = "tvtp_ui_locale"
    private const val KEY = "tag"

    fun read(context: Context): String {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        return if (raw.isNullOrBlank()) UiLanguageTags.ENGLISH else UiLanguageTags.normalize(raw)
    }

    fun hasStored(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains(KEY)

    fun persist(context: Context, tag: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, UiLanguageTags.normalize(tag))
            .commit()
    }

    fun wrap(base: Context): Context {
        if (!hasStored(base)) return base
        val locale = Locale.forLanguageTag(read(base))
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }

    fun applyToResources(context: Context, tag: String) {
        val locale = Locale.forLanguageTag(UiLanguageTags.normalize(tag))
        Locale.setDefault(locale)
        val resources = context.resources
        val config = Configuration(resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        @Suppress("DEPRECATION")
        resources.updateConfiguration(config, resources.displayMetrics)
    }
}
