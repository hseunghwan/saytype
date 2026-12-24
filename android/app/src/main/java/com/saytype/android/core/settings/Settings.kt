package com.saytype.android.core.settings

import com.saytype.android.core.language.LanguageCode
import com.saytype.android.core.language.LanguageVariant
import com.saytype.android.core.language.UiLanguage
import com.saytype.android.core.session.SessionConfig
import kotlinx.serialization.Serializable

@Serializable
enum class Appearance { System, Light, Dark }

@Serializable
enum class DockSide { Left, Right }

@Serializable
enum class Retention(val seconds: Long?) {
    Never(0),
    Day(86_400),
    Week(7 * 86_400),
    Month(30 * 86_400),
    Year(365 * 86_400),
    Forever(null),
}

@Serializable
enum class PracticeStep { Dictate, EditDictation, EditSelection, Translate }

@Serializable
enum class SetupStep {
    Privacy,
    Server,
    Microphone,
    EnableKeyboard,
    SwitchKeyboard,
    PracticeDictate,
    PracticeEdit,
    PracticeSelection,
    Targets,
    PracticeTranslate,
    Summary,
}

@Serializable
data class ServerSettings(
    val baseUrl: String = "",
    val token: String = "",
    val sttModel: String = "whisper-1",
    val llmModel: String = "default",
) {
    companion object {
        const val EXAMPLE_BASE_URL = "http://100.64.0.1:8787/v1"
    }
}

@Serializable
data class OnboardingFlags(
    val privacyAccepted: Boolean = false,
    val practiceDone: Set<PracticeStep> = emptySet(),
    val setupPassed: Set<SetupStep> = emptySet(),
    val finished: Boolean = false,
    val bubbleSetupDone: Boolean = false,
)

@Serializable
data class Settings(
    val server: ServerSettings = ServerSettings(),
    val recognitionLanguage: LanguageCode? = null,
    val translationTargets: List<LanguageCode> = emptyList(),
    val languageVariants: Set<LanguageVariant> = emptySet(),
    val appearance: Appearance = Appearance.System,
    val uiLanguage: UiLanguage? = null,
    val haptics: Boolean = true,
    val bubbleEnabled: Boolean = false,
    val bubbleDockSide: DockSide = DockSide.Right,
    val bubbleDockY: Float = 0.4f,
    val retention: Retention = Retention.Forever,
    val recordingLimitSeconds: Int = DEFAULT_LIMIT_SECONDS,
    val polishEnabled: Boolean = true,
    val onboarding: OnboardingFlags = OnboardingFlags(),
) {
    val sessionConfig: SessionConfig
        get() = SessionConfig(recordingLimitMs = recordingLimitSeconds * 1000L, polishEnabled = polishEnabled)

    fun withVariant(variant: LanguageVariant) =
        copy(languageVariants = languageVariants.filterNot { it.base == variant.base }.toSet() + variant)

    fun withBubbleTurnedOnOnce() =
        if (onboarding.bubbleSetupDone) this else copy(bubbleEnabled = true, onboarding = onboarding.copy(bubbleSetupDone = true))

    fun normalized() = copy(
        translationTargets = translationTargets.distinct().take(MAX_TRANSLATION_TARGETS),
        languageVariants = languageVariants.groupBy { it.base }.map { it.value.last() }.toSet(),
        bubbleDockY = bubbleDockY.coerceIn(0f, 1f),
        recordingLimitSeconds = recordingLimitSeconds.coerceIn(MIN_LIMIT_SECONDS, MAX_LIMIT_SECONDS),
    )

    companion object {
        const val MAX_TRANSLATION_TARGETS = 3
        const val DEFAULT_LIMIT_SECONDS = 900
        const val MIN_LIMIT_SECONDS = 60
        const val MAX_LIMIT_SECONDS = 1_800
    }
}
