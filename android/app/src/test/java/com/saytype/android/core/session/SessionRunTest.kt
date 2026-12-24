package com.saytype.android.core.session

import org.junit.Assert.assertEquals
import org.junit.Test

class SessionRunTest {
    private val config = SessionConfig()
    private val clip = AudioClip("/a.wav", 3_000)

    private fun run(vararg events: SessionEvent): Pair<SessionState, List<SessionEffect>> {
        val effects = mutableListOf<SessionEffect>()
        val end = events.fold<SessionEvent, SessionState>(SessionState.Idle) { state, event ->
            SessionReducer.reduce(state, event).also { effects += it.effects }.state
        }
        return end to effects
    }

    @Test
    fun tapToTalkDictationInsertsPolishedTextThenReturnsToIdle() {
        val (end, effects) = run(
            SessionEvent.Start(VoiceMode.Dictation, Interaction.Tap, config, 0),
            SessionEvent.RecorderStarted(100),
            SessionEvent.Start(VoiceMode.Dictation, Interaction.Tap, config, 3_100),
            SessionEvent.AudioCaptured(clip),
            SessionEvent.Transcribed("um hello"),
            SessionEvent.Refined("Hello."),
            SessionEvent.ResetElapsed,
        )
        assertEquals(SessionState.Idle, end)
        assertEquals(listOf(SessionEffect.Insert("Hello.")), effects.filterIsInstance<SessionEffect.Insert>())
    }

    @Test
    fun quickHoldAndReleaseLeavesNoTrace() {
        val (end, effects) = run(
            SessionEvent.Start(VoiceMode.Dictation, Interaction.Hold, config, 0),
            SessionEvent.RecorderStarted(50),
            SessionEvent.Stop(400),
        )
        assertEquals(SessionState.Idle, end)
        assertEquals(emptyList<SessionEffect>(), effects.filterIsInstance<SessionEffect.SaveHistory>())
        assertEquals(SessionEffect.DiscardRecorder, effects.last())
    }
}
