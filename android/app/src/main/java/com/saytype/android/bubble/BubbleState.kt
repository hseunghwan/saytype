package com.saytype.android.bubble

import com.saytype.android.AppLink
import com.saytype.android.core.session.ErrorKind
import com.saytype.android.core.session.SessionState

data class BubbleConditions(
    val enabled: Boolean,
    val overlayAllowed: Boolean,
    val ownKeyboardActive: Boolean,
    val locked: Boolean,
) {
    val permitted: Boolean get() = enabled && overlayAllowed
    val wanted: Boolean get() = permitted && !ownKeyboardActive && !locked
}

data class BubblePresence<Field : Any>(val field: Field? = null, val dismissed: Boolean = false) {
    fun focusOn(next: Field?) = if (next == field) this else BubblePresence(next)

    fun dismiss() = copy(dismissed = field != null)

    fun visible(conditions: BubbleConditions, busy: Boolean): Boolean = when {
        !conditions.permitted -> false
        busy -> true
        else -> conditions.wanted && field != null && !dismissed
    }
}

sealed interface Delivery {
    data object None : Delivery

    data object Inserted : Delivery

    data class Undelivered(val text: String) : Delivery

    data object Copied : Delivery
}

sealed interface FailureAction {
    data object Retry : FailureAction

    data class Open(val link: AppLink) : FailureAction
}

sealed interface BubbleFace {
    data object Idle : BubbleFace

    data class Listening(val recording: SessionState.Recording?) : BubbleFace

    data object Working : BubbleFace

    data class Done(val polished: Boolean) : BubbleFace

    data class Failed(val kind: ErrorKind, val action: FailureAction?) : BubbleFace

    data object Undelivered : BubbleFace

    data object Copied : BubbleFace

    companion object {
        fun of(state: SessionState, delivery: Delivery, polishWanted: Boolean): BubbleFace = when {
            delivery is Delivery.Undelivered -> Undelivered
            delivery == Delivery.Copied -> Copied
            else -> when (state) {
                SessionState.Idle -> Idle
                is SessionState.Starting -> Listening(null)
                is SessionState.Recording -> Listening(state)
                is SessionState.Processing -> Working
                is SessionState.Success ->
                    if (delivery == Delivery.Inserted) Done(state.result.polished || !polishWanted) else Idle
                is SessionState.Error -> Failed(state.kind, state.action)
            }
        }

        private val SessionState.Error.action: FailureAction?
            get() = when {
                kind == ErrorKind.Permission -> FailureAction.Open(AppLink.Microphone)
                kind == ErrorKind.Auth -> FailureAction.Open(AppLink.Server)
                retry != null -> FailureAction.Retry
                else -> null
            }
    }
}
