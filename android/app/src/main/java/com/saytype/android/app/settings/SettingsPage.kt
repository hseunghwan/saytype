package com.saytype.android.app.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.saytype.android.R
import com.saytype.android.app.LocalServices
import com.saytype.android.app.LocalSettings
import com.saytype.android.app.Page
import com.saytype.android.app.setup.MicrophoneAccess
import com.saytype.android.app.system.LocalSystemStatus
import com.saytype.android.app.ui.AppIcons
import com.saytype.android.app.ui.AppSheet
import com.saytype.android.app.ui.ChoiceRow
import com.saytype.android.app.ui.LanguageNames
import com.saytype.android.app.ui.PageSurface
import com.saytype.android.app.ui.PushedHeader
import com.saytype.android.app.ui.PushedPage
import com.saytype.android.app.ui.RowDivider
import com.saytype.android.app.ui.SettingRow
import com.saytype.android.app.ui.SheetRows
import com.saytype.android.app.ui.SwitchRow
import com.saytype.android.app.ui.durationText
import com.saytype.android.core.language.UiLanguage
import com.saytype.android.core.settings.Appearance
import com.saytype.android.design.OtSection
import com.saytype.android.design.OtSpacing

private val RECORDING_LIMITS = listOf(60, 180, 300, 600, 900, 1_200, 1_800)
private val DIVIDER_START = OtSpacing.rowInset + OtSpacing.xl + OtSpacing.lg

@Composable
fun SettingsPage(open: (Page) -> Unit, onBack: () -> Unit) {
    val services = LocalServices.current
    val settings = LocalSettings.current
    val system by LocalSystemStatus.current
    val locale = LocalConfiguration.current.locales[0]
    var choosingAppearance by rememberSaveable { mutableStateOf(false) }
    var choosingLimit by rememberSaveable { mutableStateOf(false) }

    PushedPage(stringResource(R.string.app_settings), onBack) {
        OtSection(title = stringResource(R.string.app_settings_voice)) {
            SettingRow(
                stringResource(R.string.app_recognition),
                { open(Page.RecognitionLanguage) },
                icon = AppIcons.Mic,
                value = settings.recognitionLanguage?.let { LanguageNames.of(it, locale) } ?: stringResource(R.string.app_recognition_auto),
            )
            RowDivider(start = DIVIDER_START)
            SwitchRow(
                stringResource(R.string.app_polish),
                settings.polishEnabled,
                { on -> services.update { it.copy(polishEnabled = on) } },
                icon = AppIcons.Polish,
                subtitle = stringResource(R.string.app_polish_body),
            )
            RowDivider(start = DIVIDER_START)
            SettingRow(
                stringResource(R.string.app_limit),
                { choosingLimit = true },
                icon = AppIcons.Timer,
                value = durationText(settings.recordingLimitSeconds * 1000L),
            )
        }
        OtSection(title = stringResource(R.string.app_settings_writing)) {
            SettingRow(
                stringResource(R.string.app_targets),
                { open(Page.TranslationTargets) },
                icon = AppIcons.Translate,
                subtitle = settings.translationTargets.joinToString { LanguageNames.of(it, locale) }.ifEmpty { stringResource(R.string.app_targets_none) },
            )
            RowDivider(start = DIVIDER_START)
            SettingRow(
                stringResource(R.string.app_variants),
                { open(Page.LanguageVariants) },
                icon = AppIcons.Variants,
                subtitle = stringResource(R.string.app_variants_row),
            )
        }
        OtSection(title = stringResource(R.string.app_settings_bubble)) {
            SwitchRow(
                stringResource(R.string.app_bubble_toggle),
                settings.bubbleEnabled && system.bubbleReady,
                { on ->
                    if (on && !(system.bubbleReady && settings.onboarding.bubbleSetupDone)) {
                        open(Page.BubbleSetup)
                    } else {
                        services.update { it.copy(bubbleEnabled = on) }
                    }
                },
                icon = AppIcons.Bubble,
                subtitle = stringResource(R.string.app_bubble_toggle_body),
            )
        }
        OtSection(title = stringResource(R.string.app_settings_app)) {
            SettingRow(
                stringResource(R.string.app_interface_language),
                { open(Page.InterfaceLanguage) },
                icon = AppIcons.Globe,
                value = settings.uiLanguage?.ownName() ?: stringResource(R.string.app_follow_system),
            )
            RowDivider(start = DIVIDER_START)
            SettingRow(
                stringResource(R.string.app_appearance),
                { choosingAppearance = true },
                icon = AppIcons.Contrast,
                value = stringResource(settings.appearance.label()),
            )
            RowDivider(start = DIVIDER_START)
            SwitchRow(
                stringResource(R.string.app_haptics),
                settings.haptics,
                { on -> services.update { it.copy(haptics = on) } },
                icon = AppIcons.Vibrate,
            )
            RowDivider(start = DIVIDER_START)
            SettingRow(stringResource(R.string.app_about), { open(Page.About) }, icon = AppIcons.Info)
        }
    }

    if (choosingAppearance) {
        AppSheet({ choosingAppearance = false }, stringResource(R.string.app_appearance)) {
            SheetRows {
                Appearance.entries.forEach { choice ->
                    ChoiceRow(stringResource(choice.label()), choice == settings.appearance, {
                        choosingAppearance = false
                        services.update { it.copy(appearance = choice) }
                    })
                }
            }
        }
    }
    if (choosingLimit) {
        AppSheet({ choosingLimit = false }, stringResource(R.string.app_limit)) {
            SheetRows {
                RECORDING_LIMITS.forEach { seconds ->
                    ChoiceRow(durationText(seconds * 1000L), seconds == settings.recordingLimitSeconds, {
                        choosingLimit = false
                        services.update { it.copy(recordingLimitSeconds = seconds) }
                    })
                }
            }
        }
    }
}

@Composable
fun MicrophonePage(onBack: () -> Unit) {
    val granted = LocalSystemStatus.current.value.microphone
    PageSurface {
        PushedHeader(stringResource(R.string.app_mic_page), onBack)
        MicrophoneAccess(granted, onDone = onBack, doneLabel = stringResource(R.string.app_done), onLater = null)
    }
}

fun UiLanguage.ownName(): String = when (this) {
    UiLanguage.En -> "English"
    UiLanguage.Ko -> "한국어"
}

@StringRes
private fun Appearance.label(): Int = when (this) {
    Appearance.System -> R.string.app_follow_system
    Appearance.Light -> R.string.app_appearance_light
    Appearance.Dark -> R.string.app_appearance_dark
}
