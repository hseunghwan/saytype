package com.saytype.android.core.session

import com.saytype.android.core.language.LanguageCode
import com.saytype.android.core.session.ProcessingPhase.Thinking
import com.saytype.android.core.session.ProcessingPhase.Transcribing
import com.saytype.android.core.session.SessionEffect.CancelReset
import com.saytype.android.core.session.SessionEffect.CancelWork
import com.saytype.android.core.session.SessionEffect.DiscardRecorder
import com.saytype.android.core.session.SessionEffect.Insert
import com.saytype.android.core.session.SessionEffect.Notify
import com.saytype.android.core.session.SessionEffect.Refine
import com.saytype.android.core.session.SessionEffect.Replace
import com.saytype.android.core.session.SessionEffect.SaveHistory
import com.saytype.android.core.session.SessionEffect.ScheduleReset
import com.saytype.android.core.session.SessionEffect.StartRecorder
import com.saytype.android.core.session.SessionEffect.StopRecorder
import com.saytype.android.core.session.SessionEffect.Transcribe
import com.saytype.android.core.session.SessionEvent.AudioCaptured
import com.saytype.android.core.session.SessionEvent.Cancel
import com.saytype.android.core.session.SessionEvent.Failed
import com.saytype.android.core.session.SessionEvent.RecorderFailed
import com.saytype.android.core.session.SessionEvent.RecorderStarted
import com.saytype.android.core.session.SessionEvent.Refined
import com.saytype.android.core.session.SessionEvent.ResetElapsed
import com.saytype.android.core.session.SessionEvent.Retry
import com.saytype.android.core.session.SessionEvent.Start
import com.saytype.android.core.session.SessionEvent.Stop
import com.saytype.android.core.session.SessionEvent.Tick
import com.saytype.android.core.session.SessionEvent.Transcribed
import com.saytype.android.core.session.SessionState.Error
import com.saytype.android.core.session.SessionState.Idle
import com.saytype.android.core.session.SessionState.Processing
import com.saytype.android.core.session.SessionState.Recording
import com.saytype.android.core.session.SessionState.Starting
import com.saytype.android.core.session.SessionState.Success
import com.saytype.android.core.storage.HistoryStatus
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class SessionReducerTest(private val case: Case) {
    data class Case(val name: String, val from: SessionState, val event: SessionEvent, val to: SessionState, val effects: List<SessionEffect>) {
        override fun toString() = name
    }

    @Test
    fun transition() {
        assertEquals(Transition(case.to, case.effects), SessionReducer.reduce(case.from, case.event))
    }

    companion object {
        private val config = SessionConfig(recordingLimitMs = 900_000, polishEnabled = true)
        private val unpolished = config.copy(polishEnabled = false)
        private val dictation = VoiceMode.Dictation
        private val translate = VoiceMode.Translation(LanguageCode("ko"))
        private val rewrite = VoiceMode.Rewrite(RewriteScope.Paragraph)
        private val clip = AudioClip("/a.wav", 4_000)

        private val recording = Recording(dictation, Interaction.Tap, startedAt = 1_000, config = config)
        private val transcribing = Processing(dictation, Transcribing, config, clip = clip)
        private val thinking = Processing(dictation, Thinking, config, clip = clip, transcript = "hello there")
        private val success = Success(SessionResult(dictation, "a", "A.", polished = true))
        private val reset = ScheduleReset(3_000)
        private val retryWindow = ScheduleReset(10_000)

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun cases() = listOf(
            Case("tap from idle starts", Idle, Start(dictation, Interaction.Tap, config, 0), Starting(dictation, Interaction.Tap, config), listOf(CancelReset, StartRecorder)),
            Case("tap from success starts", success, Start(translate, Interaction.Hold, config, 0), Starting(translate, Interaction.Hold, config), listOf(CancelReset, StartRecorder)),
            Case("tap from error starts", Error(ErrorKind.Network), Start(dictation, Interaction.Tap, config, 0), Starting(dictation, Interaction.Tap, config), listOf(CancelReset, StartRecorder)),
            Case("tap while starting is ignored", Starting(dictation, Interaction.Tap, config), Start(dictation, Interaction.Tap, config, 0), Starting(dictation, Interaction.Tap, config), emptyList()),
            Case("tap while processing is ignored", transcribing, Start(dictation, Interaction.Tap, config, 0), transcribing, emptyList()),
            Case("recorder up enters recording", Starting(dictation, Interaction.Hold, config), RecorderStarted(1_000), Recording(dictation, Interaction.Hold, 1_000, config), emptyList()),
            Case("recorder refusing to start is an error", Starting(dictation, Interaction.Tap, config), RecorderFailed(ErrorKind.Permission), Error(ErrorKind.Permission), listOf(reset)),
            Case("release before the recorder is up discards", Starting(dictation, Interaction.Hold, config), Stop(10), Idle, listOf(DiscardRecorder)),
            Case("cancel while starting discards", Starting(dictation, Interaction.Hold, config), Cancel, Idle, listOf(DiscardRecorder)),
            Case("second tap stops and transcribes", recording, Start(dictation, Interaction.Tap, config, 5_000), Processing(dictation, Transcribing, config), listOf(StopRecorder)),
            Case("release stops and transcribes", recording, Stop(5_000), Processing(dictation, Transcribing, config), listOf(StopRecorder)),
            Case("clip of exactly 0.5 s is dropped silently", recording, Stop(1_500), Idle, listOf(DiscardRecorder)),
            Case("clip just over 0.5 s is kept", recording, Stop(1_501), Processing(dictation, Transcribing, config), listOf(StopRecorder)),
            Case("cancel while recording discards", recording, Cancel, Idle, listOf(DiscardRecorder)),
            Case("recorder dying mid-recording is an error", recording, RecorderFailed(ErrorKind.AudioFailed), Error(ErrorKind.AudioFailed), listOf(reset)),
            Case("tick before the warning window changes nothing", recording, Tick(1_000 + 839_999), recording, emptyList()),
            Case("tick entering the last 60 s warns once", recording, Tick(1_000 + 840_000), recording.copy(warned = true), listOf(Notify(Notice.LimitWarning))),
            Case("tick after warning does not warn again", recording.copy(warned = true), Tick(1_000 + 850_000), recording.copy(warned = true), emptyList()),
            Case("tick at the limit stops and keeps processing", recording.copy(warned = true), Tick(1_000 + 900_000), Processing(dictation, Transcribing, config), listOf(StopRecorder, Notify(Notice.LimitReached))),
            Case("captured audio is transcribed", Processing(dictation, Transcribing, config), AudioCaptured(clip), transcribing, listOf(Transcribe(clip))),
            Case("stop failing is an error", Processing(dictation, Transcribing, config), RecorderFailed(ErrorKind.AudioFailed), Error(ErrorKind.AudioFailed), listOf(reset)),
            Case("empty transcript is silent", transcribing, Transcribed("  \n"), Error(ErrorKind.Silent), listOf(SaveHistory(dictation, "", "", clip, HistoryStatus.Silent), reset)),
            Case("transcript goes to the LLM trimmed", transcribing, Transcribed("  hello there "), thinking, listOf(Refine(dictation, "hello there"))),
            Case(
                "dictation with polish off inserts the raw transcript",
                transcribing.copy(config = unpolished), Transcribed("hello there"),
                Success(SessionResult(dictation, "hello there", "hello there", polished = false)),
                listOf(Insert("hello there"), SaveHistory(dictation, "hello there", "hello there", clip, HistoryStatus.Ok), reset),
            ),
            Case(
                "translation ignores polish off and still uses the LLM",
                Processing(translate, Transcribing, unpolished, clip = clip), Transcribed("hello"),
                Processing(translate, Thinking, unpolished, clip = clip, transcript = "hello"), listOf(Refine(translate, "hello")),
            ),
            Case(
                "refined dictation is inserted",
                thinking, Refined("Hello there."),
                Success(SessionResult(dictation, "hello there", "Hello there.", polished = true)),
                listOf(Insert("Hello there."), SaveHistory(dictation, "hello there", "Hello there.", clip, HistoryStatus.Ok), reset),
            ),
            Case(
                "refined rewrite replaces its scope",
                thinking.copy(mode = rewrite), Refined("Better."),
                Success(SessionResult(rewrite, "hello there", "Better.", polished = true)),
                listOf(Replace(RewriteScope.Paragraph, "Better."), SaveHistory(rewrite, "hello there", "Better.", clip, HistoryStatus.Ok), reset),
            ),
            Case(
                "LLM failure in dictation inserts the raw transcript",
                thinking, Failed(ErrorKind.Timeout),
                Success(SessionResult(dictation, "hello there", "hello there", polished = false)),
                listOf(Insert("hello there"), SaveHistory(dictation, "hello there", "hello there", clip, HistoryStatus.Ok), reset, Notify(Notice.PolishFailed)),
            ),
            Case(
                "blank LLM answer in dictation counts as a failure",
                thinking, Refined("   "),
                Success(SessionResult(dictation, "hello there", "hello there", polished = false)),
                listOf(Insert("hello there"), SaveHistory(dictation, "hello there", "hello there", clip, HistoryStatus.Ok), reset, Notify(Notice.PolishFailed)),
            ),
            Case(
                "LLM failure in translation inserts nothing",
                thinking.copy(mode = translate), Failed(ErrorKind.Network),
                Error(ErrorKind.Network, RetryPoint(translate, clip, config)),
                listOf(SaveHistory(translate, "hello there", "", clip, HistoryStatus.Failed), retryWindow),
            ),
            Case(
                "LLM failure in rewrite inserts nothing",
                thinking.copy(mode = rewrite), Failed(ErrorKind.Auth),
                Error(ErrorKind.Auth, RetryPoint(rewrite, clip, config)),
                listOf(SaveHistory(rewrite, "hello there", "", clip, HistoryStatus.Failed), retryWindow),
            ),
            Case(
                "transcription failure keeps the clip for retry",
                transcribing, Failed(ErrorKind.Timeout),
                Error(ErrorKind.Timeout, RetryPoint(dictation, clip, config)),
                listOf(SaveHistory(dictation, "", "", clip, HistoryStatus.Failed), retryWindow),
            ),
            Case(
                "retry transcribes the kept clip again",
                Error(ErrorKind.Timeout, RetryPoint(translate, clip, config)), Retry,
                Processing(translate, Transcribing, config, clip = clip), listOf(CancelReset, Transcribe(clip)),
            ),
            Case("retry without a clip is ignored", Error(ErrorKind.Permission), Retry, Error(ErrorKind.Permission), emptyList()),
            Case("cancel while transcribing marks history cancelled", transcribing, Cancel, Idle, listOf(CancelWork, SaveHistory(dictation, "", "", clip, HistoryStatus.Cancelled))),
            Case("cancel while thinking keeps the transcript in history", thinking, Cancel, Idle, listOf(CancelWork, SaveHistory(dictation, "hello there", "", clip, HistoryStatus.Cancelled))),
            Case("cancel before audio is captured writes no history", Processing(dictation, Transcribing, config), Cancel, Idle, listOf(CancelWork)),
            Case("late transcript after thinking started is ignored", thinking, Transcribed("again"), thinking, emptyList()),
            Case("refined text while transcribing is ignored", transcribing, Refined("x"), transcribing, emptyList()),
            Case("reset timer returns success to idle", success, ResetElapsed, Idle, emptyList()),
            Case("reset timer returns error to idle", Error(ErrorKind.Silent), ResetElapsed, Idle, emptyList()),
            Case("reset timer does not interrupt recording", recording, ResetElapsed, recording, emptyList()),
            Case("stop while idle is ignored", Idle, Stop(0), Idle, emptyList()),
        )
    }
}
