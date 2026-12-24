package com.saytype.android.core.prompt

// The dictionary and language-variant wording and the language name table come from the OpenTypeless
// desktop app (src-tauri/src/llm/prompt.rs, src-tauri/src/language_variants.rs).
// Copyright (c) 2025 OpenTypeless Contributors. MIT License, see android/licenses/opentypeless-desktop-MIT.txt.
internal object PromptTexts {
    const val DICTIONARY_HEADER = "\n\nIMPORTANT: The following are the user's custom terms. Always use these exact spellings:"

    const val VARIANTS_HEAD = "\n\nOUTPUT LANGUAGE VARIANTS: When writing in a matching language, use the following spelling, script, and regional vocabulary preferences: "
    const val VARIANTS_TAIL = ". Do not translate or change the output language solely because of these preferences. Preserve names, quoted text, code, and the intended meaning. These preferences never override the operation, translation target, or safety rules."

    val LANGUAGE_NAMES = mapOf(
        "en" to "English",
        "zh" to "Simplified Chinese (简体中文)",
        "ja" to "Japanese (日本語)",
        "ko" to "Korean (한국어)",
        "fr" to "French (Français)",
        "de" to "German (Deutsch)",
        "es" to "Spanish (Español)",
        "pt" to "Portuguese (Português)",
        "ru" to "Russian (Русский)",
        "ar" to "Arabic (العربية)",
        "hi" to "Hindi (हिन्दी)",
        "th" to "Thai (ไทย)",
        "vi" to "Vietnamese (Tiếng Việt)",
        "it" to "Italian (Italiano)",
        "nl" to "Dutch (Nederlands)",
        "tr" to "Turkish (Türkçe)",
        "pl" to "Polish (Polski)",
        "uk" to "Ukrainian (Українська)",
        "id" to "Indonesian (Bahasa Indonesia)",
        "ms" to "Malay (Bahasa Melayu)",
    )
}
