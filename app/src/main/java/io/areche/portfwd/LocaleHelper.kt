package io.areche.portfwd

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

object LocaleHelper {
    fun preference(): String {
        val locales = AppCompatDelegate.getApplicationLocales()
        if (locales.isEmpty) return "system"
        val tag = locales.toLanguageTags().substringBefore(',').substringBefore('-')
        return if (tag == "es" || tag == "en") tag else "system"
    }

    fun setPreference(value: String) {
        when (value) {
            "es", "en" -> AppCompatDelegate.setApplicationLocales(
                LocaleListCompat.forLanguageTags(value)
            )
            else -> AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
        }
    }

    fun localizedContext(context: Context): Context {
        val locales = AppCompatDelegate.getApplicationLocales()
        if (locales.isEmpty) return context
        val tags = locales.toLanguageTags()
        if (tags.isBlank()) return context
        val configuration = Configuration(context.resources.configuration)
        configuration.setLocales(LocaleList.forLanguageTags(tags))
        return context.createConfigurationContext(configuration)
    }

    fun getString(context: Context, @StringRes id: Int, vararg args: Any): String {
        val localized = localizedContext(context)
        return if (args.isEmpty()) localized.getString(id) else localized.getString(id, *args)
    }
}
