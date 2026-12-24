package com.saytype.android.app.server

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saytype.android.R
import com.saytype.android.app.LocalServices
import com.saytype.android.app.LocalSettings
import com.saytype.android.app.Page
import com.saytype.android.app.ui.AppIcons
import com.saytype.android.app.ui.LabeledField
import com.saytype.android.app.ui.RowDivider
import com.saytype.android.app.ui.SettingRow
import com.saytype.android.app.ui.TabHeader
import com.saytype.android.design.OtPillButton
import com.saytype.android.design.OtSection
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtTheme
import com.saytype.android.design.PillStyle

@Composable
fun ServerTab(open: (Page) -> Unit) {
    val monitor = LocalServices.current.monitor
    val saved = LocalSettings.current.server
    val check by monitor.check.collectAsStateWithLifecycle()
    val draft = rememberServerDraft(saved)
    val focus = LocalFocusManager.current
    LaunchedEffect(Unit) { monitor.refresh() }

    Column(Modifier.verticalScroll(rememberScrollState())) {
        TabHeader(stringResource(R.string.app_tab_server))
        Column(
            Modifier.fillMaxWidth().padding(horizontal = OtSpacing.page).padding(bottom = OtSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(OtSpacing.xl),
        ) {
            Text(stringResource(R.string.app_server_intro), style = OtTheme.type.body, color = OtTheme.colors.textSecondary)
            if (draft.differsFrom(saved)) {
                Text(stringResource(R.string.app_server_unsaved), style = OtTheme.type.footnote, color = OtTheme.colors.textTertiary)
            } else {
                ServerCheckCard(check)
            }
            AddressAndToken(draft)
            OtPillButton(
                stringResource(if (draft.differsFrom(saved)) R.string.app_server_save_test else R.string.app_server_test),
                onClick = {
                    focus.clearFocus()
                    draft.submit()?.let(monitor::saveAndTest)
                },
                modifier = Modifier.fillMaxWidth(),
                style = if (draft.differsFrom(saved)) PillStyle.Primary else PillStyle.Secondary,
                enabled = check != ServerCheck.Running,
            )
            Column(verticalArrangement = Arrangement.spacedBy(OtSpacing.lg)) {
                LabeledField(
                    label = stringResource(R.string.app_server_stt_model),
                    value = draft.sttModel,
                    onValueChange = { draft.sttModel = it },
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
                )
                LabeledField(
                    label = stringResource(R.string.app_server_llm_model),
                    value = draft.llmModel,
                    onValueChange = { draft.llmModel = it },
                    helper = stringResource(R.string.app_server_model_help),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
                )
            }
            OtSection(title = stringResource(R.string.app_server_more)) {
                SettingRow(stringResource(R.string.app_settings), { open(Page.Settings) }, icon = AppIcons.Settings)
                RowDivider()
                SettingRow(stringResource(R.string.app_about), { open(Page.About) }, icon = AppIcons.Info)
            }
        }
    }
}
