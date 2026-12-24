package com.saytype.android.keyboard

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

const val HOLD_MS = 300L
private const val REPEAT_DELAY_MS = 400L
private const val REPEAT_MS = 55L

enum class HoldAnswer { Accept, TreatAsTap }

private enum class Finger { Lifted, Lost }

interface HoldListener {
    fun onHold(topInRoot: Float): HoldAnswer

    fun onMove(position: Offset)

    fun onRelease()

    fun onAbort()
}

@Composable
fun Modifier.tapOrHold(onTap: () -> Unit, hold: HoldListener, onPressed: (Boolean) -> Unit = {}): Modifier {
    val tap by rememberUpdatedState(onTap)
    val listener by rememberUpdatedState(hold)
    val pressed by rememberUpdatedState(onPressed)
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    return onGloballyPositioned { coordinates = it }.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            pressed(true)
            try {
                val early = withTimeoutOrNull(HOLD_MS) { awaitUp(down.id) {} }
                val origin = coordinates
                when {
                    early == Finger.Lifted -> tap()
                    early == Finger.Lost -> Unit
                    origin == null || listener.onHold(origin.positionInRoot().y) == HoldAnswer.TreatAsTap ->
                        if (awaitUp(down.id) {} == Finger.Lifted) tap()
                    awaitUp(down.id) { listener.onMove(origin.localToRoot(it)) } == Finger.Lifted -> listener.onRelease()
                    else -> listener.onAbort()
                }
            } finally {
                pressed(false)
            }
        }
    }
}

private suspend fun AwaitPointerEventScope.awaitUp(id: PointerId, onMove: (Offset) -> Unit): Finger {
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == id } ?: return Finger.Lost
        if (change.changedToUp()) {
            change.consume()
            return Finger.Lifted
        }
        if (change.isConsumed) return Finger.Lost
        onMove(change.position)
        change.consume()
    }
}

@Composable
fun Modifier.repeatWhileHeld(onPressed: (Boolean) -> Unit, action: () -> Unit): Modifier {
    val run by rememberUpdatedState(action)
    val pressed by rememberUpdatedState(onPressed)
    return pointerInput(Unit) {
        coroutineScope {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                pressed(true)
                val repeating = repeatFrom(this@coroutineScope) { run() }
                try {
                    awaitUp(down.id) {}
                } finally {
                    repeating.cancel()
                    pressed(false)
                }
            }
        }
    }
}

private fun repeatFrom(scope: CoroutineScope, action: () -> Unit) = scope.launch {
    action()
    delay(REPEAT_DELAY_MS)
    while (true) {
        action()
        delay(REPEAT_MS)
    }
}
