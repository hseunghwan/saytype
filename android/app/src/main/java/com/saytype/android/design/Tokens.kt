package com.saytype.android.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val LightInk = Color(0xFF1A1A1A)
private val DarkInk = Color(0xFFF0F0F0)

@Immutable
data class OtColors(
    val bgPrimary: Color,
    val bgSecondary: Color,
    val bgTertiary: Color,
    val bgElevated: Color,
    val fillThin: Color,
    val fillTough: Color,
    val fillSelected: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val textDisabled: Color,
    val accent: Color,
    val onAccent: Color,
    val accentText: Color,
    val accentSoft: Color,
    val action: Color,
    val onAction: Color,
    val warning: Color,
    val error: Color,
    val border: Color,
    val borderThin: Color,
    val isDark: Boolean,
) {
    val scrim = Color(0xFF000000).copy(alpha = if (isDark) 0.6f else 0.4f)

    companion object {
        val Light = OtColors(
            bgPrimary = Color(0xFFFFFFFF),
            bgSecondary = Color(0xFFF3F3F3),
            bgTertiary = Color(0xFFE8E8E8),
            bgElevated = Color(0xFFFFFFFF),
            fillThin = LightInk.copy(alpha = 0.05f),
            fillTough = LightInk.copy(alpha = 0.09f),
            fillSelected = LightInk.copy(alpha = 0.16f),
            textPrimary = Color(0xFF161616),
            textSecondary = Color(0xFF474747),
            textTertiary = Color(0xFF666666),
            textDisabled = Color(0xFFA3A3A3),
            accent = Color(0xFF3554C8),
            onAccent = Color(0xFFFFFFFF),
            accentText = Color(0xFF3554C8),
            accentSoft = Color(0xFFE6EBFA),
            action = Color(0xFF1E1E1E),
            onAction = Color(0xFFFFFFFF),
            warning = Color(0xFFA14800),
            error = Color(0xFFC4162A),
            border = LightInk.copy(alpha = 0.2f),
            borderThin = LightInk.copy(alpha = 0.1f),
            isDark = false,
        )

        val Dark = OtColors(
            bgPrimary = Color(0xFF161616),
            bgSecondary = Color(0xFF212121),
            bgTertiary = Color(0xFF2C2C2C),
            bgElevated = Color(0xFF242424),
            fillThin = DarkInk.copy(alpha = 0.06f),
            fillTough = DarkInk.copy(alpha = 0.1f),
            fillSelected = DarkInk.copy(alpha = 0.2f),
            textPrimary = Color(0xFFEFEFEF),
            textSecondary = Color(0xFFC2C2C2),
            textTertiary = Color(0xFF9C9C9C),
            textDisabled = Color(0xFF686868),
            accent = Color(0xFF8FA3FF),
            onAccent = Color(0xFF10153A),
            accentText = Color(0xFFA3B4FF),
            accentSoft = Color(0xFF262E52),
            action = Color(0xFFEDEDED),
            onAction = Color(0xFF141414),
            warning = Color(0xFFFFB061),
            error = Color(0xFFFF7B86),
            border = DarkInk.copy(alpha = 0.24f),
            borderThin = DarkInk.copy(alpha = 0.1f),
            isDark = true,
        )
    }
}

object FixedFloatingColors {
    val surface = Color(0xFF202020)
    val outline = Color(0xFFFFFFFF).copy(alpha = 0.22f)
    val ink = Color(0xFFF2F2F2)
    val live = OtColors.Light.accent
    val onLive = OtColors.Light.onAccent
    val error = OtColors.Dark.error
}

@Immutable
data class KeyboardColors(
    val surface: Color,
    val key: Color,
    val keyPressed: Color,
    val keyText: Color,
    val talk: Color,
    val onTalk: Color,
    val live: Color,
    val onLive: Color,
) {
    companion object {
        fun from(colors: OtColors) = KeyboardColors(
            surface = if (colors.isDark) Color(0xFF1C1C1C) else Color(0xFFE8E8E8),
            key = if (colors.isDark) Color(0xFF333333) else Color(0xFFFFFFFF),
            keyPressed = if (colors.isDark) Color(0xFF454545) else Color(0xFFD6D6D6),
            keyText = colors.textPrimary,
            talk = colors.action,
            onTalk = colors.onAction,
            live = colors.accent,
            onLive = colors.onAccent,
        )
    }
}

@Immutable
data class OtTypography(
    val caption: TextStyle,
    val footnote: TextStyle,
    val body: TextStyle,
    val bodyStrong: TextStyle,
    val bodyLarge: TextStyle,
    val headline: TextStyle,
    val title: TextStyle,
    val display: TextStyle,
) {
    companion object {
        private val WholeWords = LineBreak.Simple.copy(wordBreak = LineBreak.WordBreak.Phrase)

        val Default = OtTypography(
            caption = style(fontSize = 13.sp, lineHeight = 18.sp),
            footnote = style(fontSize = 15.sp, lineHeight = 22.sp),
            body = style(fontSize = 17.sp, lineHeight = 26.sp),
            bodyStrong = style(fontSize = 17.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
            bodyLarge = style(fontSize = 19.sp, lineHeight = 29.sp),
            headline = style(fontSize = 19.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold),
            title = style(fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold),
            display = style(fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold),
        )

        fun forLocales(locales: LocaleList) = with(Default) {
            OtTypography(
                caption = caption.copy(localeList = locales),
                footnote = footnote.copy(localeList = locales),
                body = body.copy(localeList = locales),
                bodyStrong = bodyStrong.copy(localeList = locales),
                bodyLarge = bodyLarge.copy(localeList = locales),
                headline = headline.copy(localeList = locales),
                title = title.copy(localeList = locales),
                display = display.copy(localeList = locales),
            )
        }

        private fun style(fontSize: TextUnit, lineHeight: TextUnit, fontWeight: FontWeight? = null) =
            TextStyle(fontSize = fontSize, lineHeight = lineHeight, fontWeight = fontWeight, lineBreak = WholeWords)
    }
}

object OtSpacing {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val xxxl = 48.dp
    val page = 24.dp
    val rowInset = 16.dp
}

object OtRadius {
    val xs = 6.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
}

object OtMotion {
    const val FAST_MS = 150
    const val STANDARD_MS = 200
    const val SHEET_MS = 280
}
