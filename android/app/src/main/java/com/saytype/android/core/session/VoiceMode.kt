package com.saytype.android.core.session

import com.saytype.android.core.language.LanguageCode

enum class RewriteScope { All, Paragraph, Selection }

sealed interface VoiceMode {
    data object Dictation : VoiceMode

    data class Translation(val target: LanguageCode) : VoiceMode

    data class Rewrite(val scope: RewriteScope) : VoiceMode

    data object HelpMeWrite : VoiceMode
}

enum class Interaction { Tap, Hold }
