package com.saytype.android.core.language

import kotlinx.serialization.Serializable

@Serializable
@JvmInline
value class LanguageCode(val value: String) {
    init {
        require(PATTERN.matches(value)) { "Not a language code: $value" }
    }

    val base: String get() = value.substringBefore('-')

    override fun toString() = value

    companion object {
        private val PATTERN = Regex("[a-z]{2,3}(-[A-Z][A-Za-z]{1,3})?")

        fun parse(raw: String): LanguageCode? = raw.trim().let { if (PATTERN.matches(it)) LanguageCode(it) else null }
    }
}

@Serializable
enum class UiLanguage(val code: String) {
    En("en"),
    Ko("ko"),
}

@Serializable
enum class LanguageVariant(val code: String, val label: String) {
    EnUs("en-US", "US English"),
    EnGb("en-GB", "UK English"),
    EnAu("en-AU", "Australian English"),
    EnCa("en-CA", "Canadian English"),
    ZhCn("zh-CN", "Simplified Chinese (Mainland China)"),
    ZhHk("zh-HK", "Traditional Chinese (Hong Kong)"),
    ZhTw("zh-TW", "Traditional Chinese (Taiwan)"),
    EsMx("es-MX", "Mexican Spanish"),
    EsEs("es-ES", "Spanish (Spain)"),
    EsUs("es-US", "Spanish (United States)"),
    FrFr("fr-FR", "French (France)"),
    FrCa("fr-CA", "Canadian French"),
    PtPt("pt-PT", "European Portuguese"),
    PtBr("pt-BR", "Brazilian Portuguese"),
    ;

    val base: String get() = code.substringBefore('-')
}
