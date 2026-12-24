package com.saytype.android.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.intl.LocaleList
import com.saytype.android.core.settings.Appearance

private val LocalOtColors = staticCompositionLocalOf { OtColors.Light }
private val LocalOtTypography = staticCompositionLocalOf { OtTypography.Default }

object OtTheme {
    val colors: OtColors
        @Composable @ReadOnlyComposable get() = LocalOtColors.current

    val keyboard: KeyboardColors
        @Composable @ReadOnlyComposable get() = KeyboardColors.from(LocalOtColors.current)

    val type: OtTypography
        @Composable @ReadOnlyComposable get() = LocalOtTypography.current
}

@Composable
fun OtTheme(appearance: Appearance = Appearance.System, content: @Composable () -> Unit) {
    val dark = when (appearance) {
        Appearance.System -> isSystemInDarkTheme()
        Appearance.Light -> false
        Appearance.Dark -> true
    }
    val colors = if (dark) OtColors.Dark else OtColors.Light
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = colors.accent,
        onPrimary = colors.onAccent,
        background = colors.bgPrimary,
        onBackground = colors.textPrimary,
        surface = colors.bgElevated,
        onSurface = colors.textPrimary,
        onSurfaceVariant = colors.textSecondary,
        outline = colors.border,
        error = colors.error,
    )
    val locales = LocalConfiguration.current.locales.toLanguageTags()
    val type = remember(locales) { OtTypography.forLocales(LocaleList(locales)) }
    CompositionLocalProvider(LocalOtColors provides colors, LocalOtTypography provides type) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
