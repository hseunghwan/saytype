package com.saytype.android.core.session

import com.saytype.android.core.audio.AudioRecorder
import com.saytype.android.core.audio.RecorderException
import com.saytype.android.core.gateway.Gateway
import com.saytype.android.core.gateway.GatewayException
import com.saytype.android.core.gateway.complete
import com.saytype.android.core.prompt.PromptBuilder
import com.saytype.android.core.settings.Retention
import com.saytype.android.core.settings.Settings
import com.saytype.android.core.stats.Stats
import com.saytype.android.core.storage.DictionaryRepository
import com.saytype.android.core.storage.HistoryEntry
import com.saytype.android.core.storage.HistoryRepository
import com.saytype.android.core.storage.HistoryStatus
import com.saytype.android.core.text.EditorContext
import com.saytype.android.core.text.InsertionSpacing
import com.saytype.android.core.text.TextTarget
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

class VoiceSessionController(
    private val scope: CoroutineScope,
    private val recorder: AudioRecorder,
    private val settings: StateFlow<Settings>,
    private val gateway: suspend () -> Gateway,
    private val history: HistoryRepository,
    private val dictionary: DictionaryRepository,
    private val clock: () -> Long,
    private val wallClock: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _state = MutableStateFlow<SessionState>(SessionState.Idle)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    val levels: Flow<FloatArray> = recorder.levels

    private val _notices = MutableSharedFlow<Notice>(extraBufferCapacity = 8)
    val notices: SharedFlow<Notice> = _notices.asSharedFlow()

    private var target: TextTarget? = null
    private var context: EditorContext = EditorContext.Empty
    private var work: Job? = null
    private var reset: Job? = null
    private var ticker: Job? = null

    fun start(target: TextTarget, mode: VoiceMode, interaction: Interaction) {
        val event = SessionEvent.Start(mode, interaction, settings.value.sessionConfig, clock())
        if (SessionReducer.reduce(_state.value, event).state is SessionState.Starting) {
            this.target = target
            context = target.context()
        }
        dispatch(event)
    }

    fun stop() = dispatch(SessionEvent.Stop(clock()))

    fun stopFor(target: TextTarget) {
        if (this.target === target) stop()
    }

    fun cancel() = dispatch(SessionEvent.Cancel)

    fun retry() = dispatch(SessionEvent.Retry)

    private fun dispatch(event: SessionEvent) {
        val transition = SessionReducer.reduce(_state.value, event)
        _state.value = transition.state
        tick(transition.state)
        transition.effects.forEach(::run)
    }

    private fun tick(state: SessionState) {
        if (state is SessionState.Recording) {
            if (ticker == null) {
                ticker = scope.launch {
                    while (true) {
                        delay(TICK_MS)
                        dispatch(SessionEvent.Tick(clock()))
                    }
                }
            }
        } else {
            ticker?.cancel()
            ticker = null
        }
    }

    private fun run(effect: SessionEffect) {
        when (effect) {
            SessionEffect.StartRecorder -> scope.launch {
                try {
                    recorder.start()
                    if (_state.value is SessionState.Starting) dispatch(SessionEvent.RecorderStarted(clock())) else recorder.discard()
                } catch (e: RecorderException) {
                    dispatch(SessionEvent.RecorderFailed(e.kind))
                }
            }
            SessionEffect.StopRecorder -> scope.launch {
                try {
                    val clip = recorder.stop()
                    if (_state.value is SessionState.Processing) dispatch(SessionEvent.AudioCaptured(clip)) else File(clip.path).delete()
                } catch (e: RecorderException) {
                    dispatch(SessionEvent.RecorderFailed(e.kind))
                }
            }
            SessionEffect.DiscardRecorder -> recorder.discard()
            is SessionEffect.Transcribe -> work = launchWork {
                val wav = withContext(io) { File(effect.clip.path).readBytes() }
                val current = settings.value
                val prompt = PromptBuilder.sttPrompt(dictionary.termList())
                SessionEvent.Transcribed(gateway().transcribe(wav, current.recognitionLanguage, prompt))
            }
            is SessionEffect.Refine -> work = launchWork {
                val current = settings.value
                val messages = PromptBuilder.messages(
                    effect.mode, effect.transcript, context, dictionary.termList(), current.languageVariants,
                )
                SessionEvent.Refined(PromptBuilder.readReply(effect.mode, gateway().complete(messages)))
            }
            SessionEffect.CancelWork -> work?.cancel()
            is SessionEffect.Insert -> target?.let { it.insert(InsertionSpacing.fit(effect.text, it.context())) }
            is SessionEffect.Replace -> target?.replace(effect.scope, effect.text)
            is SessionEffect.SaveHistory -> save(effect)
            is SessionEffect.Notify -> _notices.tryEmit(effect.notice)
            is SessionEffect.ScheduleReset -> {
                reset?.cancel()
                reset = scope.launch {
                    delay(effect.delayMs)
                    dispatch(SessionEvent.ResetElapsed)
                }
            }
            SessionEffect.CancelReset -> reset?.cancel()
        }
    }

    private fun launchWork(block: suspend () -> SessionEvent): Job = scope.launch {
        val event = try {
            block()
        } catch (e: GatewayException) {
            SessionEvent.Failed(e.kind)
        } catch (e: IOException) {
            SessionEvent.Failed(ErrorKind.AudioFailed)
        }
        dispatch(event)
    }

    private fun save(effect: SessionEffect.SaveHistory) {
        val retention = settings.value.retention
        val entry = HistoryEntry(
            createdAt = wallClock(),
            mode = effect.mode,
            rawText = effect.rawText,
            refinedText = effect.refinedText,
            audioPath = effect.clip?.path,
            status = effect.status,
            durationMs = effect.clip?.durationMs ?: 0,
            wordCount = Stats.countWords(effect.refinedText.ifEmpty { effect.rawText }),
            appPackage = context.packageName,
        )
        if (retention == Retention.Never && effect.status == HistoryStatus.Failed) return
        scope.launch { history.save(entry, retention) }
    }

    companion object {
        const val TICK_MS = 100L
    }
}
