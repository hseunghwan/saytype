package com.saytype.android.app.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saytype.android.R
import com.saytype.android.app.LocalServices
import com.saytype.android.app.LocalSettings
import com.saytype.android.app.server.AddressAndToken
import com.saytype.android.app.server.ServerCheck
import com.saytype.android.app.server.ServerCheckCard
import com.saytype.android.app.server.rememberServerDraft
import com.saytype.android.app.system.LocalSystemStatus
import com.saytype.android.app.system.MicrophoneAnswer
import com.saytype.android.app.system.SystemScreens
import com.saytype.android.app.system.SystemStatus
import com.saytype.android.app.system.rememberMicrophoneRequest
import com.saytype.android.app.ui.AppIcons
import com.saytype.android.app.ui.AppSheet
import com.saytype.android.app.ui.NoticeCard
import com.saytype.android.app.ui.NumberedSteps
import com.saytype.android.app.ui.Scene
import com.saytype.android.app.ui.SceneIllustration
import com.saytype.android.app.ui.StepBody
import com.saytype.android.app.ui.StepTitle
import com.saytype.android.app.ui.TextAction
import com.saytype.android.app.ui.Tone
import com.saytype.android.design.OtPillButton
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtTheme
import kotlinx.coroutines.delay

private const val GRANTED_PAUSE_MS = 900L
private const val PICKER_SETTLE_MS = 500L

@Composable
fun AdvanceWhen(granted: Boolean, onAdvance: () -> Unit) {
    val advance by rememberUpdatedState(onAdvance)
    val grantedAtEntry = remember { granted }
    LaunchedEffect(granted) {
        if (granted && !grantedAtEntry) {
            delay(GRANTED_PAUSE_MS)
            advance()
        }
    }
}

@Stable
class SettingsTrip(private val open: () -> Unit) {
    private var away = false
    var cameBackEmpty by mutableStateOf(false)
        private set

    fun start() {
        away = true
        cameBackEmpty = false
        open()
    }

    fun returned(granted: Boolean) {
        if (!away) return
        away = false
        cameBackEmpty = !granted
    }

    fun dismiss() {
        cameBackEmpty = false
    }
}

@Composable
fun rememberSettingsTrip(granted: (SystemStatus) -> Boolean, open: () -> Unit): SettingsTrip {
    val context = LocalContext.current
    val trip = remember { SettingsTrip(open) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { trip.returned(granted(SystemStatus.read(context))) }
    return trip
}

@Composable
fun ColumnScope.ServerStep(onNext: () -> Unit) {
    val monitor = LocalServices.current.monitor
    val saved = LocalSettings.current.server
    val check by monitor.check.collectAsStateWithLifecycle()
    val draft = rememberServerDraft(saved)
    val focus = LocalFocusManager.current
    val current = !draft.differsFrom(saved)
    val connected = current && check is ServerCheck.Ready
    StepBody(
        footer = {
            OtPillButton(
                stringResource(if (connected) R.string.app_continue else R.string.app_setup_server_connect),
                onClick = {
                    focus.clearFocus()
                    if (connected) onNext() else draft.submit()?.let(monitor::saveAndTest)
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = check != ServerCheck.Running,
            )
            if (!connected) TextAction(stringResource(R.string.app_setup_later), onNext)
        },
    ) {
        StepTitle(stringResource(R.string.app_setup_server_title), stringResource(R.string.app_setup_server_body))
        AddressAndToken(draft)
        if (current) ServerCheckCard(check)
    }
}

@Composable
fun ColumnScope.MicrophoneStep(onNext: () -> Unit) {
    val granted = LocalSystemStatus.current.value.microphone
    AdvanceWhen(granted, onNext)
    MicrophoneAccess(granted, onDone = onNext, doneLabel = stringResource(R.string.app_continue), onLater = onNext)
}

@Composable
fun ColumnScope.MicrophoneAccess(granted: Boolean, onDone: () -> Unit, doneLabel: String, onLater: (() -> Unit)?) {
    val request = rememberMicrophoneRequest()
    val blocked = request.answer == MicrophoneAnswer.Blocked
    StepBody(
        footer = {
            OtPillButton(
                when {
                    granted -> doneLabel
                    blocked -> stringResource(R.string.app_open_app_settings)
                    else -> stringResource(R.string.app_mic_allow)
                },
                onClick = { if (granted) onDone() else request.run() },
                modifier = Modifier.fillMaxWidth(),
            )
            if (!granted && onLater != null) TextAction(stringResource(R.string.app_setup_later), onLater)
        },
    ) {
        SceneIllustration(Scene.Microphone)
        StepTitle(
            stringResource(if (granted) R.string.app_mic_on_title else R.string.app_mic_title),
            stringResource(if (granted) R.string.app_mic_on_body else R.string.app_mic_body),
        )
        when {
            granted -> Unit
            blocked -> {
                NoticeCard(
                    stringResource(R.string.app_mic_blocked),
                    body = stringResource(R.string.app_mic_blocked_body),
                    tone = Tone.Warning,
                    icon = AppIcons.MicOff,
                )
                NumberedSteps(
                    listOf(
                        stringResource(R.string.app_mic_step_permissions),
                        stringResource(R.string.app_mic_step_allow),
                        stringResource(R.string.app_step_return),
                    ),
                )
            }
            request.answer == MicrophoneAnswer.Denied -> NoticeCard(
                stringResource(R.string.app_mic_denied),
                body = stringResource(R.string.app_mic_denied_body),
                tone = Tone.Warning,
                icon = AppIcons.MicOff,
            )
        }
    }
}

@Composable
fun ColumnScope.EnableKeyboardStep(onNext: () -> Unit) {
    val context = LocalContext.current
    val enabled = LocalSystemStatus.current.value.keyboardEnabled
    val trip = rememberSettingsTrip({ it.keyboardEnabled }) { SystemScreens.keyboards(context) }
    AdvanceWhen(enabled, onNext)
    StepBody(
        footer = {
            OtPillButton(
                stringResource(if (enabled) R.string.app_continue else R.string.app_enable_open),
                onClick = { if (enabled) onNext() else trip.start() },
                modifier = Modifier.fillMaxWidth(),
            )
            if (!enabled) TextAction(stringResource(R.string.app_setup_later), onNext)
        },
    ) {
        SceneIllustration(Scene.EnableKeyboard)
        StepTitle(
            stringResource(if (enabled) R.string.app_enable_done_title else R.string.app_enable_title),
            stringResource(if (enabled) R.string.app_enable_done_body else R.string.app_enable_body),
        )
        if (!enabled) {
            NumberedSteps(
                listOf(
                    stringResource(R.string.app_enable_step_switch),
                    stringResource(R.string.app_enable_step_warning),
                    stringResource(R.string.app_step_return),
                ),
            )
        }
    }
    if (trip.cameBackEmpty && !enabled) {
        NotYetSheet(
            title = stringResource(R.string.app_enable_missed),
            body = stringResource(R.string.app_enable_missed_body),
            action = stringResource(R.string.app_enable_open),
            trip = trip,
        )
    }
}

@Composable
fun NotYetSheet(title: String, body: String, action: String, trip: SettingsTrip, extra: (@Composable () -> Unit)? = null) {
    AppSheet(trip::dismiss, title) {
        Column(Modifier.padding(horizontal = OtSpacing.page), verticalArrangement = Arrangement.spacedBy(OtSpacing.lg)) {
            Text(body, style = OtTheme.type.body, color = OtTheme.colors.textSecondary)
            extra?.invoke()
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                OtPillButton(action, trip::start, Modifier.fillMaxWidth())
                TextAction(stringResource(R.string.app_not_now), trip::dismiss)
            }
        }
    }
}

@Composable
fun ColumnScope.SwitchKeyboardStep(onNext: () -> Unit) {
    val context = LocalContext.current
    val selected = LocalSystemStatus.current.value.keyboardSelected
    val focused = LocalWindowInfo.current.isWindowFocused
    val trip = remember { SettingsTrip { SystemScreens.keyboardPicker(context) } }
    LaunchedEffect(focused) {
        if (focused) {
            delay(PICKER_SETTLE_MS)
            trip.returned(SystemStatus.read(context).keyboardSelected)
        }
    }
    AdvanceWhen(selected, onNext)
    StepBody(
        footer = {
            OtPillButton(
                stringResource(if (selected) R.string.app_continue else R.string.app_switch_open),
                onClick = { if (selected) onNext() else trip.start() },
                modifier = Modifier.fillMaxWidth(),
            )
            if (!selected) TextAction(stringResource(R.string.app_setup_later), onNext)
        },
    ) {
        SceneIllustration(Scene.SwitchKeyboard)
        StepTitle(
            stringResource(if (selected) R.string.app_switch_done_title else R.string.app_switch_title),
            stringResource(if (selected) R.string.app_switch_done_body else R.string.app_switch_body),
        )
        if (trip.cameBackEmpty && !selected) {
            NoticeCard(
                stringResource(R.string.app_switch_missed),
                body = stringResource(R.string.app_switch_missed_body),
                tone = Tone.Warning,
                icon = AppIcons.Keyboard,
            )
        }
    }
}
