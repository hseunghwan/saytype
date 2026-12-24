package com.saytype.android.bubble

import com.saytype.android.AppLink
import com.saytype.android.core.session.AudioClip
import com.saytype.android.core.session.ErrorKind
import com.saytype.android.core.session.RetryPoint
import com.saytype.android.core.session.SessionConfig
import com.saytype.android.core.session.SessionResult
import com.saytype.android.core.session.SessionState
import com.saytype.android.core.session.VoiceMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BubbleStateTest {
    private val ready = BubbleConditions(enabled = true, overlayAllowed = true, ownKeyboardActive = false, locked = false)
    private val focused = BubblePresence(field = "message")

    @Test
    fun showsOnlyForAFocusedFieldUnderAnotherKeyboard() {
        assertTrue(focused.visible(ready, busy = false))
        assertFalse(BubblePresence<String>().visible(ready, busy = false))
        assertFalse(focused.visible(ready.copy(ownKeyboardActive = true), busy = false))
        assertFalse(focused.visible(ready.copy(locked = true), busy = false))
        assertFalse(focused.visible(ready.copy(enabled = false), busy = false))
        assertFalse(focused.visible(ready.copy(overlayAllowed = false), busy = false))
    }

    @Test
    fun aRunningSessionStaysReachableAfterTheFieldIsLostButNotWithoutPermission() {
        assertTrue(BubblePresence<String>().visible(ready, busy = true))
        assertFalse(BubblePresence<String>().visible(ready.copy(overlayAllowed = false), busy = true))
        assertFalse(BubblePresence<String>().visible(ready.copy(enabled = false), busy = true))
    }

    @Test
    fun dismissalLastsUntilTheNextFieldFocus() {
        val dismissed = focused.dismiss()
        assertFalse(dismissed.visible(ready, busy = false))
        assertFalse(dismissed.focusOn("message").visible(ready, busy = false))
        assertTrue(dismissed.focusOn("subject").visible(ready, busy = false))
        assertTrue(dismissed.focusOn(null).focusOn("message").visible(ready, busy = false))
    }

    @Test
    fun successOffersUndoOnlyWhileTheTextIsInTheField() {
        val polished = SessionState.Success(SessionResult(VoiceMode.Dictation, "um hi", "Hi.", polished = true))
        val raw = SessionState.Success(SessionResult(VoiceMode.Dictation, "um hi", "um hi", polished = false))
        assertEquals(BubbleFace.Done(polished = true), BubbleFace.of(polished, Delivery.Inserted, polishWanted = true))
        assertEquals(BubbleFace.Done(polished = false), BubbleFace.of(raw, Delivery.Inserted, polishWanted = true))
        assertEquals(BubbleFace.Done(polished = true), BubbleFace.of(raw, Delivery.Inserted, polishWanted = false))
        assertEquals(BubbleFace.Idle, BubbleFace.of(polished, Delivery.None, polishWanted = true))
    }

    @Test
    fun undeliveredTextOutlivesTheSession() {
        assertEquals(BubbleFace.Undelivered, BubbleFace.of(SessionState.Idle, Delivery.Undelivered("Hi."), polishWanted = true))
    }

    @Test
    fun errorsOfferTheActionThatCanFixThem() {
        val retry = RetryPoint(VoiceMode.Dictation, AudioClip("a.wav", 2_000), SessionConfig())
        fun face(kind: ErrorKind, retry: RetryPoint?) = BubbleFace.of(SessionState.Error(kind, retry), Delivery.None, polishWanted = true)
        assertEquals(BubbleFace.Failed(ErrorKind.Network, FailureAction.Retry), face(ErrorKind.Network, retry))
        assertEquals(BubbleFace.Failed(ErrorKind.Auth, FailureAction.Open(AppLink.Server)), face(ErrorKind.Auth, retry))
        assertEquals(BubbleFace.Failed(ErrorKind.Permission, FailureAction.Open(AppLink.Microphone)), face(ErrorKind.Permission, null))
        assertEquals(BubbleFace.Failed(ErrorKind.Silent, null), face(ErrorKind.Silent, null))
    }
}
