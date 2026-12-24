package com.saytype.android.app.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.saytype.android.R
import com.saytype.android.app.LocalServices
import com.saytype.android.app.LocalSettings
import com.saytype.android.app.system.AppLocale
import com.saytype.android.app.ui.AppIcons
import com.saytype.android.app.ui.AppSheet
import com.saytype.android.app.ui.ChoiceRow
import com.saytype.android.app.ui.Copy
import com.saytype.android.app.ui.EmptyState
import com.saytype.android.app.ui.IconAction
import com.saytype.android.app.ui.LanguageNames
import com.saytype.android.app.ui.PageSurface
import com.saytype.android.app.ui.PushedHeader
import com.saytype.android.app.ui.PushedPage
import com.saytype.android.app.ui.RowDivider
import com.saytype.android.app.ui.Scene
import com.saytype.android.app.ui.SceneIllustration
import com.saytype.android.app.ui.SearchField
import com.saytype.android.app.ui.SettingRow
import com.saytype.android.app.ui.SheetRows
import com.saytype.android.app.ui.string
import com.saytype.android.core.language.LanguageCode
import com.saytype.android.core.language.LanguageVariant
import com.saytype.android.core.language.UiLanguage
import com.saytype.android.core.settings.Settings
import com.saytype.android.design.OtSection
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtTheme
import kotlinx.coroutines.launch

@Composable
fun RecognitionLanguagePage(onBack: () -> Unit) {
    val services = LocalServices.current
    val current = LocalSettings.current.recognitionLanguage
    val locale = LocalConfiguration.current.locales[0]
    var query by rememberSaveable { mutableStateOf("") }
    val options = remember(locale) { LanguageNames.recognition(locale) }
    val shown = remember(options, query) { options.filter { it.matches(query) } }

    fun choose(code: LanguageCode?) {
        services.update { it.copy(recognitionLanguage = code) }
        onBack()
    }

    PageSurface {
        PushedHeader(stringResource(R.string.app_recognition), onBack)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
            item {
                Column(
                    Modifier.padding(horizontal = OtSpacing.page).padding(bottom = OtSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(OtSpacing.lg),
                ) {
                    Text(stringResource(R.string.app_recognition_body), style = OtTheme.type.body, color = OtTheme.colors.textSecondary)
                    SearchField(query, { query = it }, stringResource(R.string.app_language_search))
                }
            }
            if (query.isBlank()) {
                item {
                    ChoiceRow(
                        stringResource(R.string.app_recognition_auto),
                        current == null,
                        { choose(null) },
                        Modifier.padding(horizontal = OtSpacing.xs),
                        subtitle = stringResource(R.string.app_recognition_auto_body),
                    )
                }
            }
            items(shown, key = { it.code.value }) { option ->
                ChoiceRow(
                    option.name,
                    option.code == current,
                    { choose(option.code) },
                    Modifier.padding(horizontal = OtSpacing.xs),
                    subtitle = option.nativeName.takeIf { it != option.name },
                )
            }
            if (shown.isEmpty()) item { NoLanguage(query) }
        }
    }
}

@Composable
private fun NoLanguage(query: String) =
    EmptyState(AppIcons.Search, stringResource(R.string.app_dictionary_no_match, query.trim()), stringResource(R.string.app_language_none_body))

@Composable
fun TranslationTargetsPage(onBack: () -> Unit) {
    PushedPage(stringResource(R.string.app_targets), onBack) {
        SceneIllustration(Scene.Translate)
        Text(Copy(R.string.app_targets_intro, R.string.keyboard_talk).string(), style = OtTheme.type.body, color = OtTheme.colors.textSecondary)
        TargetsEditor()
    }
}

@Composable
fun TargetsEditor() {
    val services = LocalServices.current
    val targets = LocalSettings.current.translationTargets
    val locale = LocalConfiguration.current.locales[0]
    var adding by rememberSaveable { mutableStateOf(false) }
    val room = Settings.MAX_TRANSLATION_TARGETS - targets.size
    OtSection {
        targets.forEach { code ->
            val name = LanguageNames.of(code, locale)
            SettingRow(name, null, trailing = {
                IconAction(
                    AppIcons.Close,
                    stringResource(R.string.app_targets_remove, name),
                    { services.update { it.copy(translationTargets = it.translationTargets - code) } },
                    tint = OtTheme.colors.textSecondary,
                )
            })
            RowDivider()
        }
        if (room > 0) {
            SettingRow(
                stringResource(R.string.app_targets_add),
                { adding = true },
                icon = AppIcons.Add,
                titleColor = OtTheme.colors.textPrimary,
                trailing = {},
            )
        } else {
            Text(
                stringResource(R.string.app_targets_full),
                style = OtTheme.type.footnote,
                color = OtTheme.colors.textTertiary,
                modifier = Modifier.padding(OtSpacing.lg),
            )
        }
    }
    if (adding) {
        TargetPicker(targets, onDismiss = { adding = false }) { code ->
            adding = false
            services.update { it.copy(translationTargets = it.translationTargets + code) }
        }
    }
}

@Composable
private fun TargetPicker(chosen: List<LanguageCode>, onDismiss: () -> Unit, onPick: (LanguageCode) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    var query by rememberSaveable { mutableStateOf("") }
    val options = remember(locale, chosen) { LanguageNames.translation(locale).filter { it.code !in chosen } }
    val shown = options.filter { it.matches(query) }
    AppSheet(onDismiss, stringResource(R.string.app_targets_add)) {
        SearchField(
            query,
            { query = it },
            stringResource(R.string.app_language_search),
            Modifier.padding(horizontal = OtSpacing.page).padding(bottom = OtSpacing.sm),
        )
        SheetRows {
            shown.forEach { option ->
                ChoiceRow(option.name, false, { onPick(option.code) }, subtitle = option.nativeName.takeIf { it != option.name })
            }
        }
        if (shown.isEmpty()) NoLanguage(query)
    }
}

@Composable
fun LanguageVariantsPage(onBack: () -> Unit) {
    val services = LocalServices.current
    val chosen = LocalSettings.current.languageVariants
    val locale = LocalConfiguration.current.locales[0]
    PushedPage(stringResource(R.string.app_variants), onBack) {
        Text(stringResource(R.string.app_variants_body), style = OtTheme.type.body, color = OtTheme.colors.textSecondary)
        LanguageVariant.entries.groupBy { it.base }.forEach { (base, variants) ->
            OtSection(title = LanguageNames.of(LanguageCode(base), locale)) {
                ChoiceRow(
                    stringResource(R.string.app_variants_none),
                    variants.none { it in chosen },
                    { services.update { it.copy(languageVariants = it.languageVariants - variants.toSet()) } },
                )
                variants.forEach { variant ->
                    RowDivider()
                    ChoiceRow(LanguageNames.of(variant, locale), variant in chosen, { services.update { it.withVariant(variant) } })
                }
            }
        }
        Text(stringResource(R.string.app_variants_others), style = OtTheme.type.footnote, color = OtTheme.colors.textTertiary)
    }
}

@Composable
fun InterfaceLanguagePage(onBack: () -> Unit) {
    val activity = LocalActivity.current ?: return
    val current = LocalSettings.current.uiLanguage
    val scope = rememberCoroutineScope()
    PushedPage(stringResource(R.string.app_interface_language), onBack) {
        OtSection {
            ChoiceRow(stringResource(R.string.app_follow_system), current == null, { scope.launch { AppLocale.choose(activity, null) } })
            UiLanguage.entries.forEach { language ->
                RowDivider()
                ChoiceRow(language.ownName(), language == current, { scope.launch { AppLocale.choose(activity, language) } })
            }
        }
        Text(stringResource(R.string.app_interface_language_body), style = OtTheme.type.footnote, color = OtTheme.colors.textTertiary)
    }
}
