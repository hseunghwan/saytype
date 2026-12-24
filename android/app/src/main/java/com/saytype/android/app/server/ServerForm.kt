package com.saytype.android.app.server

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.saytype.android.R
import com.saytype.android.app.ui.AppIcons
import com.saytype.android.app.ui.IconAction
import com.saytype.android.app.ui.LabeledField
import com.saytype.android.app.ui.NoticeCard
import com.saytype.android.app.ui.Tone
import com.saytype.android.app.ui.mono
import com.saytype.android.core.settings.ServerSettings
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtTheme
import kotlinx.coroutines.launch

@Stable
class ServerDraft(address: String, token: String, sttModel: String, llmModel: String) {
    var address by mutableStateOf(address)
    var token by mutableStateOf(token)
    var sttModel by mutableStateOf(sttModel)
    var llmModel by mutableStateOf(llmModel)
    var showProblems by mutableStateOf(false)

    val parsed: ServerAddress get() = ServerAddress.parse(address)

    fun submit(): ServerSettings? {
        val valid = parsed as? ServerAddress.Valid
        showProblems = valid == null
        if (valid == null) return null
        val defaults = ServerSettings()
        address = valid.url
        token = token.trim()
        sttModel = sttModel.trim().ifEmpty { defaults.sttModel }
        llmModel = llmModel.trim().ifEmpty { defaults.llmModel }
        return ServerSettings(address, token, sttModel, llmModel)
    }

    fun differsFrom(saved: ServerSettings) =
        address != saved.baseUrl || token != saved.token || sttModel != saved.sttModel || llmModel != saved.llmModel

    companion object {
        val Saver = listSaver<ServerDraft, String>(
            save = { listOf(it.address, it.token, it.sttModel, it.llmModel) },
            restore = { ServerDraft(it[0], it[1], it[2], it[3]) },
        )
    }
}

@Composable
fun rememberServerDraft(saved: ServerSettings): ServerDraft =
    rememberSaveable(saver = ServerDraft.Saver) { ServerDraft(saved.baseUrl, saved.token, saved.sttModel, saved.llmModel) }

@Composable
fun AddressAndToken(draft: ServerDraft) {
    var revealed by rememberSaveable { mutableStateOf(false) }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(OtSpacing.lg)) {
        LabeledField(
            label = stringResource(R.string.app_server_address),
            value = draft.address,
            onValueChange = {
                draft.address = it
                draft.showProblems = false
            },
            placeholder = ServerSettings.EXAMPLE_BASE_URL,
            helper = stringResource(R.string.app_server_address_help),
            error = (draft.parsed as? ServerAddress.Problem)?.takeIf { draft.showProblems }?.let { stringResource(it.message()) },
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
        )
        LabeledField(
            label = stringResource(R.string.app_server_token),
            value = draft.token,
            onValueChange = { draft.token = it },
            placeholder = stringResource(R.string.app_server_token_hint),
            helper = stringResource(R.string.app_server_token_help),
            textStyle = if (draft.token.isEmpty()) OtTheme.type.body else OtTheme.type.body.mono(),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            visualTransformation = if (revealed) VisualTransformation.None else PasswordVisualTransformation(),
            trailing = {
                if (draft.token.isEmpty()) {
                    IconAction(AppIcons.Paste, stringResource(R.string.app_server_token_paste), {
                        scope.launch {
                            clipboard.getClipEntry()?.clipData?.getItemAt(0)?.text?.let { draft.token = it.toString().trim() }
                        }
                    }, tint = OtTheme.colors.textSecondary)
                } else {
                    IconAction(
                        if (revealed) AppIcons.EyeOff else AppIcons.Eye,
                        stringResource(if (revealed) R.string.app_server_token_hide else R.string.app_server_token_show),
                        { revealed = !revealed },
                        tint = OtTheme.colors.textSecondary,
                    )
                }
            },
        )
    }
}

@Composable
fun ServerCheckCard(check: ServerCheck, modifier: Modifier = Modifier) {
    AnimatedContent(check, modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) { shown ->
        when (shown) {
            ServerCheck.Unknown -> Unit
            ServerCheck.Running -> Row(
                Modifier.padding(OtSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(OtSpacing.md),
            ) {
                CircularProgressIndicator(Modifier.size(20.dp), color = OtTheme.colors.textSecondary, strokeWidth = 2.dp)
                Text(stringResource(R.string.app_server_checking), style = OtTheme.type.body, color = OtTheme.colors.textSecondary)
            }
            is ServerCheck.Ready -> NoticeCard(
                title = stringResource(R.string.app_server_ready),
                body = stringResource(R.string.app_server_ready_body, shown.sttModel ?: "?", shown.llmModel ?: "?"),
                icon = AppIcons.Check,
            )
            is ServerCheck.Failed -> NoticeCard(
                title = stringResource(shown.problem.title()),
                body = stringResource(shown.problem.advice()),
                tone = Tone.Error,
                icon = AppIcons.Warning,
            )
        }
    }
}

@StringRes
private fun ServerAddress.Problem.message(): Int = when (this) {
    ServerAddress.Problem.Empty -> R.string.app_address_empty
    ServerAddress.Problem.NotHttp -> R.string.app_address_not_http
    ServerAddress.Problem.Malformed -> R.string.app_address_malformed
}

@StringRes
fun ServerProblem.title(): Int = when (this) {
    ServerProblem.BadAddress -> R.string.app_problem_bad_address
    ServerProblem.Unreachable -> R.string.app_problem_unreachable
    ServerProblem.WrongAddress -> R.string.app_problem_wrong_address
    ServerProblem.ModelNotLoaded -> R.string.app_problem_model
    ServerProblem.NoToken -> R.string.app_problem_no_token
    ServerProblem.WrongToken -> R.string.app_problem_wrong_token
}

@StringRes
fun ServerProblem.advice(): Int = when (this) {
    ServerProblem.BadAddress -> R.string.app_problem_bad_address_body
    ServerProblem.Unreachable -> R.string.app_problem_unreachable_body
    ServerProblem.WrongAddress -> R.string.app_problem_wrong_address_body
    ServerProblem.ModelNotLoaded -> R.string.app_problem_model_body
    ServerProblem.NoToken -> R.string.app_problem_no_token_body
    ServerProblem.WrongToken -> R.string.app_problem_wrong_token_body
}
