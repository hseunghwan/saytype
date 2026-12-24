package com.saytype.android.keyboard

import android.content.res.Configuration
import android.os.Build
import android.view.Window
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.saytype.android.AppLink
import com.saytype.android.R
import com.saytype.android.core.language.UiLanguage
import com.saytype.android.core.session.ErrorKind
import com.saytype.android.core.session.Notice
import com.saytype.android.core.session.SessionConfig
import com.saytype.android.core.session.SessionState
import com.saytype.android.core.settings.Appearance
import com.saytype.android.design.OtTheme
import com.saytype.android.design.OtToastState
import kotlinx.coroutines.flow.Flow
import java.util.Locale

private val PORTRAIT_HEIGHT = 320.dp
private val LANDSCAPE_HEIGHT = 216.dp

private const val MAX_FONT_SCALE = 1.15f

@Composable
fun KeyboardRoot(
    model: KeyboardModel,
    appearance: Appearance,
    language: UiLanguage,
    window: Window?,
    levels: Flow<FloatArray>,
    notices: Flow<Notice>,
    learned: Flow<List<String>>,
    messages: Flow<Int>,
    actions: KeyboardActions,
) {
    Localized(language) {
        OtTheme(appearance) {
            val toasts = remember { OtToastState() }
            KeyboardToasts(model.session, toasts, notices, learned, messages, actions)
            val surface = OtTheme.keyboard.surface
            StyleWindow(window, surface.toArgb(), light = !OtTheme.colors.isDark)
            KeepScreenOn(model.session is SessionState.Recording)

            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(MAX_FONT_SCALE))) {
                val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
                val navigation = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                val height = (if (landscape) LANDSCAPE_HEIGHT else PORTRAIT_HEIGHT) + navigation
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(height)
                        .background(surface)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
                ) {
                    KeyboardScreen(model, levels, toasts, landscape, actions)
                }
            }
        }
    }
}

@Composable
private fun Localized(language: UiLanguage, content: @Composable () -> Unit) {
    val base = LocalContext.current
    val configuration = LocalConfiguration.current
    val localized = remember(base, configuration, language) {
        base.createConfigurationContext(Configuration(configuration).apply { setLocale(Locale.forLanguageTag(language.code)) })
    }
    CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides localized.resources.configuration,
        content = content,
    )
}

@Composable
private fun StyleWindow(window: Window?, color: Int, light: Boolean) {
    SideEffect {
        window ?: return@SideEffect
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            @Suppress("DEPRECATION")
            window.navigationBarColor = color
        }
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars = light
    }
}

@Composable
private fun KeepScreenOn(on: Boolean) {
    val view = LocalView.current
    SideEffect { view.keepScreenOn = on }
}

@Composable
private fun KeyboardToasts(
    session: SessionState,
    toasts: OtToastState,
    notices: Flow<Notice>,
    learned: Flow<List<String>>,
    messages: Flow<Int>,
    actions: KeyboardActions,
) {
    val context by rememberUpdatedState(LocalContext.current)
    LaunchedEffect(session) {
        if (session !is SessionState.Error) return@LaunchedEffect
        val text = context.getString(session.kind.message)
        val page = session.kind.page
        when {
            page != null -> toasts.show(text, context.getString(R.string.keyboard_settings), ERROR_MS) { actions.open(page) }
            session.retry != null -> toasts.show(text, context.getString(R.string.keyboard_retry), ERROR_MS, actions::retry)
            else -> toasts.show(text, durationMs = ERROR_MS)
        }
    }
    LaunchedEffect(notices) {
        notices.collect {
            when (it) {
                Notice.LimitWarning -> actions.haptic()
                Notice.LimitReached -> toasts.show(context.getString(R.string.error_recording_limit))
                Notice.PolishFailed -> toasts.show(context.getString(R.string.notice_polish_failed), durationMs = LONG_MS)
            }
        }
    }
    LaunchedEffect(learned) {
        learned.collect { toasts.show(context.getString(R.string.keyboard_learned, it.joinToString(", "))) }
    }
    LaunchedEffect(messages) {
        messages.collect { toasts.show(context.getString(it)) }
    }
}

private const val ERROR_MS = SessionConfig.RESET_DELAY_MS
private const val LONG_MS = 5_000L

private val ErrorKind.page: AppLink?
    get() = when (this) {
        ErrorKind.Auth -> AppLink.Server
        ErrorKind.Permission -> AppLink.Microphone
        else -> null
    }

private val ErrorKind.message: Int
    get() = when (this) {
        ErrorKind.AudioFailed -> R.string.error_audio_failed
        ErrorKind.Permission -> R.string.error_permission
        ErrorKind.Network -> R.string.error_network
        ErrorKind.Auth -> R.string.error_auth
        ErrorKind.RecordingLimit -> R.string.error_recording_limit
        ErrorKind.Timeout -> R.string.error_timeout
        ErrorKind.Silent -> R.string.error_silent
        ErrorKind.Unknown -> R.string.error_unknown
    }
