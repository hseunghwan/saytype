package com.saytype.android.core.session

enum class ErrorKind {
    AudioFailed,
    Permission,
    Network,
    Auth,
    RecordingLimit,
    Timeout,
    Silent,
    Unknown,
}

enum class ProcessingPhase { Transcribing, Thinking }

data class SessionConfig(
    val recordingLimitMs: Long = DEFAULT_LIMIT_MS,
    val polishEnabled: Boolean = true,
) {
    companion object {
        const val DEFAULT_LIMIT_MS = 900_000L
        const val WARNING_MS = 60_000L
        const val MIN_CLIP_MS = 500L
        const val RESET_DELAY_MS = 3_000L
        const val RETRY_WINDOW_MS = 10_000L
    }
}

data class AudioClip(val path: String, val durationMs: Long)

data class SessionResult(
    val mode: VoiceMode,
    val transcript: String,
    val output: String,
    val polished: Boolean,
)

data class RetryPoint(val mode: VoiceMode, val clip: AudioClip, val config: SessionConfig)

sealed interface SessionState {
    data object Idle : SessionState

    data class Starting(
        val mode: VoiceMode,
        val interaction: Interaction,
        val config: SessionConfig,
    ) : SessionState

    data class Recording(
        val mode: VoiceMode,
        val interaction: Interaction,
        val startedAt: Long,
        val config: SessionConfig,
        val warned: Boolean = false,
    ) : SessionState {
        fun remainingMs(now: Long): Long = (config.recordingLimitMs - (now - startedAt)).coerceAtLeast(0)
    }

    data class Processing(
        val mode: VoiceMode,
        val phase: ProcessingPhase,
        val config: SessionConfig,
        val clip: AudioClip? = null,
        val transcript: String? = null,
    ) : SessionState

    data class Success(val result: SessionResult) : SessionState

    data class Error(val kind: ErrorKind, val retry: RetryPoint? = null) : SessionState
}
