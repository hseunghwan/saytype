package com.saytype.android.app.system

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import com.saytype.android.core
import com.saytype.android.core.language.UiLanguage
import kotlinx.coroutines.runBlocking
import java.util.Locale

object AppLocale {
    private val systemManaged = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun wrap(base: Context): Context {
        if (systemManaged) return base
        val language = runBlocking { base.core.settingsRepository.current().uiLanguage } ?: return base
        val locale = Locale.forLanguageTag(language.code)
        Locale.setDefault(locale)
        return base.createConfigurationContext(Configuration(base.resources.configuration).apply { setLocale(locale) })
    }

    suspend fun choose(activity: Activity, language: UiLanguage?) {
        activity.core.settingsRepository.update { it.copy(uiLanguage = language) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.getSystemService(LocaleManager::class.java).applicationLocales =
                language?.let { LocaleList.forLanguageTags(it.code) } ?: LocaleList.getEmptyLocaleList()
        } else {
            activity.recreate()
        }
    }

    suspend fun adoptSystemChoice(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val chosen = context.getSystemService(LocaleManager::class.java).applicationLocales
        val language = if (chosen.isEmpty) null else UiLanguage.entries.firstOrNull { it.code == chosen[0].language }
        val repository = context.core.settingsRepository
        if (repository.current().uiLanguage != language) repository.update { it.copy(uiLanguage = language) }
    }
}
