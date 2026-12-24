package com.saytype.android.core.session

import com.saytype.android.core.session.SessionConfig.Companion.MIN_CLIP_MS
import com.saytype.android.core.session.SessionConfig.Companion.RESET_DELAY_MS
import com.saytype.android.core.session.SessionConfig.Companion.RETRY_WINDOW_MS
import com.saytype.android.core.session.SessionConfig.Companion.WARNING_MS
import com.saytype.android.core.session.SessionState.Error
import com.saytype.android.core.session.SessionState.Idle
import com.saytype.android.core.session.SessionState.Processing
import com.saytype.android.core.session.SessionState.Recording
import com.saytype.android.core.session.SessionState.Starting
import com.saytype.android.core.session.SessionState.Success
import com.saytype.android.core.storage.HistoryStatus

sealed interface SessionEvent {
    data class Start(
        val mode: VoiceMode,
        val interaction: Interaction,
        val config: SessionConfig,
        val now: Long,
    ) : SessionEvent

    data class Stop(val now: Long) : SessionEvent

    data object Cancel : SessionEvent

    data class Tick(val now: Long) : SessionEvent

    data class RecorderStarted(val now: Long) : SessionEvent

    data class RecorderFailed(val kind: ErrorKind) : SessionEvent

    data class AudioCaptured(val clip: AudioClip) : SessionEvent

    data class Transcribed(val text: String) : SessionEvent

    data class Refined(val text: String) : SessionEvent

    data class Failed(val kind: ErrorKind) : SessionEvent

    data object Retry : SessionEvent

    data object ResetElapsed : SessionEvent
}

enum class Notice { LimitWarning, LimitReached, PolishFailed }

sealed interface SessionEffect {
    data object StartRecorder : SessionEffect

    data object StopRecorder : SessionEffect

    data object DiscardRecorder : SessionEffect

    data class Transcribe(val clip: AudioClip) : SessionEffect

    data class Refine(val mode: VoiceMode, val transcript: String) : SessionEffect

    data object CancelWork : SessionEffect

    data class Insert(val text: String) : SessionEffect

    data class Replace(val scope: RewriteScope, val text: String) : SessionEffect

    data class SaveHistory(
        val mode: VoiceMode,
        val rawText: String,
        val refinedText: String,
        val clip: AudioClip?,
        val status: HistoryStatus,
    ) : SessionEffect

    data class Notify(val notice: Notice) : SessionEffect

    data class ScheduleReset(val delayMs: Long) : SessionEffect

    data object CancelReset : SessionEffect
}

data class Transition(val state: SessionState, val effects: List<SessionEffect> = emptyList())

object SessionReducer {
    fun reduce(state: SessionState, event: SessionEvent): Transition = when (state) {
        Idle, is Success -> idle(state, event)
        is Error -> error(state, event)
        is Starting -> starting(state, event)
        is Recording -> recording(state, event)
        is Processing -> processing(state, event)
    }

    private fun idle(state: SessionState, event: SessionEvent): Transition = when (event) {
        is SessionEvent.Start -> start(event)
        SessionEvent.ResetElapsed -> Transition(Idle)
        else -> Transition(state)
    }

    private fun error(state: Error, event: SessionEvent): Transition = when (event) {
        SessionEvent.Retry -> state.retry?.let {
            Transition(
                Processing(it.mode, ProcessingPhase.Transcribing, it.config, clip = it.clip),
                listOf(SessionEffect.CancelReset, SessionEffect.Transcribe(it.clip)),
            )
        } ?: Transition(state)
        else -> idle(state, event)
    }

    private fun start(event: SessionEvent.Start) = Transition(
        Starting(event.mode, event.interaction, event.config),
        listOf(SessionEffect.CancelReset, SessionEffect.StartRecorder),
    )

    private fun starting(state: Starting, event: SessionEvent): Transition = when (event) {
        is SessionEvent.RecorderStarted ->
            Transition(Recording(state.mode, state.interaction, event.now, state.config))
        is SessionEvent.RecorderFailed -> fail(event.kind, retry = null)
        is SessionEvent.Stop, SessionEvent.Cancel -> Transition(Idle, listOf(SessionEffect.DiscardRecorder))
        else -> Transition(state)
    }

    private fun recording(state: Recording, event: SessionEvent): Transition = when (event) {
        is SessionEvent.Start -> finish(state, event.now)
        is SessionEvent.Stop -> finish(state, event.now)
        is SessionEvent.Tick -> tick(state, event.now)
        SessionEvent.Cancel -> Transition(Idle, listOf(SessionEffect.DiscardRecorder))
        is SessionEvent.RecorderFailed -> fail(event.kind, retry = null)
        else -> Transition(state)
    }

    private fun finish(state: Recording, now: Long): Transition =
        if (now - state.startedAt <= MIN_CLIP_MS) {
            Transition(Idle, listOf(SessionEffect.DiscardRecorder))
        } else {
            Transition(
                Processing(state.mode, ProcessingPhase.Transcribing, state.config),
                listOf(SessionEffect.StopRecorder),
            )
        }

    private fun tick(state: Recording, now: Long): Transition {
        val remaining = state.remainingMs(now)
        return when {
            remaining == 0L -> finish(state, now).let { it.copy(effects = it.effects + SessionEffect.Notify(Notice.LimitReached)) }
            remaining <= WARNING_MS && !state.warned ->
                Transition(state.copy(warned = true), listOf(SessionEffect.Notify(Notice.LimitWarning)))
            else -> Transition(state)
        }
    }

    private fun processing(state: Processing, event: SessionEvent): Transition = when (event) {
        is SessionEvent.AudioCaptured ->
            if (state.clip == null) {
                Transition(state.copy(clip = event.clip), listOf(SessionEffect.Transcribe(event.clip)))
            } else {
                Transition(state)
            }
        is SessionEvent.RecorderFailed -> fail(event.kind, retry = null)
        is SessionEvent.Transcribed -> transcribed(state, event.text.trim())
        is SessionEvent.Refined -> refined(state, event.text)
        is SessionEvent.Failed -> failed(state, event.kind)
        SessionEvent.Cancel -> Transition(
            Idle,
            listOfNotNull(
                SessionEffect.CancelWork,
                state.clip?.let { history(state, state.transcript.orEmpty(), "", HistoryStatus.Cancelled) },
            ),
        )
        else -> Transition(state)
    }

    private fun transcribed(state: Processing, text: String): Transition {
        if (state.phase != ProcessingPhase.Transcribing) return Transition(state)
        return when {
            text.isEmpty() -> Transition(
                Error(ErrorKind.Silent),
                listOf(history(state, "", "", HistoryStatus.Silent), SessionEffect.ScheduleReset(RESET_DELAY_MS)),
            )
            state.mode == VoiceMode.Dictation && !state.config.polishEnabled -> succeed(state, text, text, polished = false)
            else -> Transition(
                state.copy(phase = ProcessingPhase.Thinking, transcript = text),
                listOf(SessionEffect.Refine(state.mode, text)),
            )
        }
    }

    private fun refined(state: Processing, text: String): Transition {
        val transcript = state.transcript
        if (state.phase != ProcessingPhase.Thinking || transcript == null) return Transition(state)
        if (text.isBlank()) return failed(state, ErrorKind.Unknown)
        return succeed(state, transcript, text, polished = true)
    }

    private fun failed(state: Processing, kind: ErrorKind): Transition {
        val transcript = state.transcript
        if (state.phase == ProcessingPhase.Thinking && transcript != null && state.mode == VoiceMode.Dictation) {
            return succeed(state, transcript, transcript, polished = false).let {
                it.copy(effects = it.effects + SessionEffect.Notify(Notice.PolishFailed))
            }
        }
        val retry = state.clip?.let { RetryPoint(state.mode, it, state.config) }
        return fail(kind, retry).let {
            it.copy(effects = listOf(history(state, transcript.orEmpty(), "", HistoryStatus.Failed)) + it.effects)
        }
    }

    private fun succeed(state: Processing, transcript: String, output: String, polished: Boolean): Transition {
        val apply = when (val mode = state.mode) {
            is VoiceMode.Rewrite -> SessionEffect.Replace(mode.scope, output)
            else -> SessionEffect.Insert(output)
        }
        return Transition(
            Success(SessionResult(state.mode, transcript, output, polished)),
            listOf(apply, history(state, transcript, output, HistoryStatus.Ok), SessionEffect.ScheduleReset(RESET_DELAY_MS)),
        )
    }

    private fun fail(kind: ErrorKind, retry: RetryPoint?) =
        Transition(Error(kind, retry), listOf(SessionEffect.ScheduleReset(if (retry == null) RESET_DELAY_MS else RETRY_WINDOW_MS)))

    private fun history(state: Processing, raw: String, refined: String, status: HistoryStatus) =
        SessionEffect.SaveHistory(state.mode, raw, refined, state.clip, status)
}
