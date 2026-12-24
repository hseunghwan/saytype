package com.saytype.android.keyboard

import androidx.compose.runtime.Immutable
import com.saytype.android.AppLink
import com.saytype.android.core.language.LanguageCode
import com.saytype.android.core.session.RewriteScope
import com.saytype.android.core.session.SessionState
import com.saytype.android.core.session.VoiceMode
import com.saytype.android.core.settings.Settings

enum class Readiness {
    Loading, Ready, NoServer, NoMicrophone, Password;

    companion object {
        fun of(settings: Settings?, microphoneGranted: Boolean, password: Boolean): Readiness = when {
            password -> Password
            settings == null -> Loading
            settings.server.token.isBlank() || settings.server.baseUrl.isBlank() -> NoServer
            !microphoneGranted -> NoMicrophone
            else -> Ready
        }
    }
}

@Immutable
data class KeyboardModel(
    val session: SessionState,
    val readiness: Readiness,
    val returnKey: ReturnKey,
    val content: FieldContent,
    val targets: List<LanguageCode>,
    val history: EditHistory,
    val held: HeldText?,
) {
    val canStart: Boolean
        get() = readiness == Readiness.Ready &&
            (session is SessionState.Idle || session is SessionState.Success || session is SessionState.Error)

    val showsHeld: Boolean get() = held != null && readiness != Readiness.Password

    val editMode: VoiceMode
        get() = when (content) {
            FieldContent.Empty -> VoiceMode.HelpMeWrite
            FieldContent.Text -> VoiceMode.Rewrite(RewriteScope.All)
            FieldContent.Selection -> VoiceMode.Rewrite(RewriteScope.Selection)
        }
}

interface KeyboardActions {
    fun start(mode: VoiceMode)

    fun stop()

    fun cancel()

    fun retry()

    fun open(link: AppLink)

    fun openApp()

    fun pressReturn()

    fun backspace()

    fun type(text: String)

    fun undo()

    fun redo()

    fun insertHeld()

    fun dropHeld()

    fun nextKeyboard()

    fun pickKeyboard()

    fun haptic()
}
