package com.saytype.android.keyboard

import com.saytype.android.core.language.LanguageCode
import com.saytype.android.core.session.RewriteScope
import com.saytype.android.core.session.VoiceMode

sealed interface Choice {
    data class Speak(val mode: VoiceMode) : Choice

    data object AddLanguage : Choice

    companion object {
        fun forMic(targets: List<LanguageCode>): List<Choice> =
            listOf(Speak(VoiceMode.Dictation)) +
                targets.map { Speak(VoiceMode.Translation(it)) }.ifEmpty { listOf(AddLanguage) }

        val ForEdit: List<Choice> = listOf(
            Speak(VoiceMode.Rewrite(RewriteScope.All)),
            Speak(VoiceMode.Rewrite(RewriteScope.Paragraph)),
        )
    }
}

enum class Anchor { Mic, Edit }

data class Hold(val anchor: Anchor, val anchorTop: Float, val choices: List<Choice>, val active: Choice? = null) {
    fun moveTo(x: Float, y: Float, width: Float): Hold = copy(active = choiceAt(x, y, width))

    private fun choiceAt(x: Float, y: Float, width: Float): Choice? {
        if (y >= anchorTop || width <= 0f) return null
        val column = (x / width * choices.size).toInt()
        return choices[column.coerceIn(choices.indices)]
    }
}
