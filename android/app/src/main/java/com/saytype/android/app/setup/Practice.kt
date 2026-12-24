package com.saytype.android.app.setup

import com.saytype.android.core.session.RewriteScope
import com.saytype.android.core.session.VoiceMode
import com.saytype.android.core.settings.PracticeStep

enum class PracticeOutcome {
    Waiting, Typed, Spoken, OtherMode;

    val canContinue: Boolean get() = this == Typed || this == Spoken

    companion object {
        fun of(step: PracticeStep, start: String, text: String, voice: VoiceMode?): PracticeOutcome = when {
            text == start || text.isBlank() -> Waiting
            voice == null -> Typed
            step.expects(voice) -> Spoken
            else -> OtherMode
        }

        private fun PracticeStep.expects(mode: VoiceMode): Boolean = when (this) {
            PracticeStep.Dictate -> mode == VoiceMode.Dictation
            PracticeStep.EditDictation -> mode is VoiceMode.Rewrite
            PracticeStep.EditSelection -> mode == VoiceMode.Rewrite(RewriteScope.Selection)
            PracticeStep.Translate -> mode is VoiceMode.Translation
        }
    }
}
