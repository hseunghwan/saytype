package com.saytype.android.keyboard

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.saytype.android.core
import com.saytype.android.core.audio.RecordingService
import com.saytype.android.core.gateway.GatewayException
import com.saytype.android.core.session.Interaction
import com.saytype.android.core.session.SessionState
import com.saytype.android.core.session.VoiceMode
import com.saytype.android.core.storage.TermSource
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Keyboard state that outlives the service, which Android destroys whenever the user switches keyboards. */
class KeyboardRuntime private constructor(private val app: Context) {
    private val core = app.core
    val desk = FieldDesk(CorrectionWatch(SystemClock::elapsedRealtime, ::learn))

    val visible = MutableStateFlow(false)

    private var speaking: FieldTarget? = null

    private val _learned = MutableSharedFlow<List<String>>(extraBufferCapacity = 4)
    val learned: SharedFlow<List<String>> = _learned.asSharedFlow()

    init {
        core.scope.launch { guardHiddenRecording() }
    }

    private suspend fun guardHiddenRecording() {
        val hiddenSince = combine(core.controller.state, visible) { state, visible ->
            (state as? SessionState.Recording)?.startedAt?.takeUnless { visible }
        }.distinctUntilChanged()
        while (true) {
            val startedAt = hiddenSince.first { it != null } ?: continue
            try {
                RecordingService.start(app, System.currentTimeMillis() - (SystemClock.elapsedRealtime() - startedAt))
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Android refused the recording service, finishing the recording", e)
                core.controller.stop()
                continue
            }
            hiddenSince.first { it == null }
            // Android crashes an app that stops a foreground service before it calls startForeground.
            RecordingService.inForeground.first { it }
            RecordingService.stop(app)
        }
    }

    fun start(target: FieldTarget, mode: VoiceMode) {
        speaking = target
        core.controller.start(target, mode, Interaction.Tap)
    }

    fun finishSpeaking() {
        speaking?.let(core.controller::stopFor)
        speaking = null
    }

    private fun learn(inserted: String, edited: String) {
        core.scope.launch {
            try {
                val terms = core.learner.learn(inserted, edited, core.dictionary.termList())
                    .filter { core.dictionary.add(it, TermSource.Auto, System.currentTimeMillis()) }
                if (terms.isNotEmpty()) _learned.emit(terms)
            } catch (e: GatewayException) {
                Log.i(TAG, "Skipped dictionary learning: ${e.kind}")
            }
        }
    }

    companion object {
        private const val TAG = "OtKeyboard"

        private var instance: KeyboardRuntime? = null

        fun get(context: Context): KeyboardRuntime =
            instance ?: KeyboardRuntime(context.applicationContext).also { instance = it }
    }
}
