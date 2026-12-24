package com.saytype.android.app.ui

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import com.saytype.android.design.OtTheme

enum class Tone { Neutral, Warning, Error }

@Composable
@ReadOnlyComposable
fun Tone.color(): Color = when (this) {
    Tone.Neutral -> OtTheme.colors.textSecondary
    Tone.Warning -> OtTheme.colors.warning
    Tone.Error -> OtTheme.colors.error
}

@Composable
@ReadOnlyComposable
fun Tone.background(): Color = when (this) {
    Tone.Neutral -> OtTheme.colors.fillThin
    Tone.Warning -> OtTheme.colors.warning.copy(alpha = 0.1f)
    Tone.Error -> OtTheme.colors.error.copy(alpha = 0.08f)
}

fun TextStyle.mono() = copy(fontFamily = FontFamily.Monospace)
