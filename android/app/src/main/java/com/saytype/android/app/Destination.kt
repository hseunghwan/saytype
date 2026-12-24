package com.saytype.android.app

import com.saytype.android.AppLink
import kotlinx.serialization.Serializable

enum class Tab { Home, History, Dictionary, Server }

@Serializable
sealed interface Page {
    @Serializable
    data object Setup : Page

    @Serializable
    data object Main : Page

    @Serializable
    data object Settings : Page

    @Serializable
    data object RecognitionLanguage : Page

    @Serializable
    data object TranslationTargets : Page

    @Serializable
    data object LanguageVariants : Page

    @Serializable
    data object InterfaceLanguage : Page

    @Serializable
    data object Microphone : Page

    @Serializable
    data object BubbleSetup : Page

    @Serializable
    data object About : Page

    @Serializable
    data class License(val file: String) : Page
}

sealed interface DeepLink {
    data class ToTab(val tab: Tab) : DeepLink

    data class ToPage(val page: Page) : DeepLink

    companion object {
        /** Android opens these activity aliases from the keyboard and accessibility settings screens. */
        private val ENTRIES = mapOf(
            "com.saytype.android.app.KeyboardSettings" to AppLink.Settings,
            "com.saytype.android.app.BubbleSettings" to AppLink.BubbleSetup,
        )

        fun parse(scheme: String?, host: String?, entry: String? = null): DeepLink? =
            (AppLink.parse(scheme, host) ?: ENTRIES[entry])?.let(::to)

        fun to(link: AppLink): DeepLink = when (link) {
            AppLink.Home -> ToTab(Tab.Home)
            AppLink.History -> ToTab(Tab.History)
            AppLink.Dictionary -> ToTab(Tab.Dictionary)
            AppLink.Server -> ToTab(Tab.Server)
            AppLink.Settings -> ToPage(Page.Settings)
            AppLink.TranslationTargets -> ToPage(Page.TranslationTargets)
            AppLink.Microphone -> ToPage(Page.Microphone)
            AppLink.BubbleSetup -> ToPage(Page.BubbleSetup)
        }
    }
}
