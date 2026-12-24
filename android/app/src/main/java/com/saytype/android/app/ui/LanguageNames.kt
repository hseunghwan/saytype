package com.saytype.android.app.ui

import com.saytype.android.core.language.LanguageCode
import com.saytype.android.core.language.LanguageVariant
import com.saytype.android.core.prompt.PromptTexts
import java.util.Locale

data class LanguageOption(val code: LanguageCode, val name: String, val nativeName: String) {
    fun matches(query: String): Boolean {
        val needle = query.trim()
        return name.contains(needle, ignoreCase = true) || nativeName.contains(needle, ignoreCase = true) || code.value.equals(needle, ignoreCase = true)
    }
}

object LanguageNames {
    private val spoken = (
        "en zh ko ja es fr de pt ru it nl tr pl uk id ms vi th ar hi af am as az ba be bg bn bo br bs ca cs cy da el et eu fa fi fo gl gu " +
            "ha haw he hr ht hu hy is jw ka kk km kn la lb ln lo lt lv mg mi mk ml mn mr mt my ne nn no oc pa ps ro sa sd si sk sl sn so sq sr su " +
            "sv sw ta te tg tk tl tt ur uz yi yo yue"
        ).split(' ').map(::LanguageCode)

    private val translatable = PromptTexts.LANGUAGE_NAMES.keys.map(::LanguageCode)

    fun recognition(ui: Locale): List<LanguageOption> = options(spoken, ui)

    fun translation(ui: Locale): List<LanguageOption> = options(translatable, ui)

    fun of(code: LanguageCode, ui: Locale): String = locale(code).getDisplayName(ui).titled(ui)

    fun of(variant: LanguageVariant, ui: Locale): String {
        val region = Locale.forLanguageTag(variant.code).getDisplayCountry(ui)
        return if (variant.base == "zh") "$region · ${if (variant == LanguageVariant.ZhCn) "简体" else "繁體"}" else region
    }

    private fun options(codes: List<LanguageCode>, ui: Locale) = codes.map { code ->
        val locale = locale(code)
        LanguageOption(code, locale.getDisplayName(ui).titled(ui), locale.getDisplayName(locale).titled(locale))
    }

    private fun locale(code: LanguageCode): Locale = Locale.forLanguageTag(if (code.value == "jw") "jv" else code.value)

    private fun String.titled(locale: Locale) = replaceFirstChar { it.titlecase(locale) }
}
