package com.stashista.core.ui

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * The app's language: null = the same as the phone. From Android 13 the system keeps it (it is also on the phone's own
 * per-app language page). Below that it is kept here, because it is needed before the database is read.
 */
object AppLanguage {
    /** Also listed in :app's `locales_config.xml`. */
    val TAGS = listOf("en", "hi", "mr")

    private fun prefs(context: Context) = context.getSharedPreferences("language", Context.MODE_PRIVATE)

    fun chosen(context: Context): String? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java).applicationLocales.let { if (it.isEmpty) null else it[0].language }
        } else {
            prefs(context).getString("tag", null)
        }

    /** Redraws the screens in the new language, with what was typed and where the person was. */
    fun set(context: Context, tag: String?) {
        if (tag == chosen(context)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(tag.orEmpty())
        } else {
            prefs(context).edit().putString("tag", tag).apply()
            setDefault(tag)
            generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()?.recreate()
        }
    }

    /** For `attachBaseContext` of every activity. From Android 13 the system does this itself. */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val tag = chosen(base)
        setDefault(tag)
        if (tag == null) return base
        return base.createConfigurationContext(Configuration().apply { setLocale(Locale.forLanguageTag(tag)) })
    }

    /** Dates and numbers that are formatted without a context follow this. */
    private fun setDefault(tag: String?) = Locale.setDefault(tag?.let(Locale::forLanguageTag) ?: Resources.getSystem().configuration.locales[0])
}
