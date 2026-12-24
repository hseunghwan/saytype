package com.saytype.android.app.history

import com.saytype.android.core.CoreGraph
import com.saytype.android.core.gateway.Gateway
import com.saytype.android.core.gateway.GatewayException
import com.saytype.android.core.gateway.complete
import com.saytype.android.core.prompt.PromptBuilder
import com.saytype.android.core.session.ErrorKind
import com.saytype.android.core.session.VoiceMode
import com.saytype.android.core.settings.Settings
import com.saytype.android.core.stats.Stats
import com.saytype.android.core.storage.HistoryEntry
import com.saytype.android.core.storage.HistoryStatus
import com.saytype.android.core.text.EditorContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

suspend fun redo(
    entry: HistoryEntry,
    wav: ByteArray,
    gateway: Gateway,
    settings: Settings,
    dictionary: List<String>,
): HistoryEntry {
    if (!entry.canRetry) return entry
    val transcript = gateway.transcribe(wav, settings.recognitionLanguage, PromptBuilder.sttPrompt(dictionary))
    if (transcript.isBlank()) return entry.copy(status = HistoryStatus.Silent, rawText = "", refinedText = "", wordCount = 0)
    val wantsRefining = when (entry.mode) {
        VoiceMode.Dictation -> settings.polishEnabled
        is VoiceMode.Translation, VoiceMode.HelpMeWrite, is VoiceMode.Rewrite -> true
    }
    val refined = if (!wantsRefining) {
        transcript
    } else {
        try {
            gateway.complete(
                PromptBuilder.messages(entry.mode, transcript, EditorContext.Empty, dictionary, settings.languageVariants),
            )
        } catch (e: GatewayException) {
            if (entry.mode != VoiceMode.Dictation) throw e
            transcript
        }
    }
    return entry.copy(status = HistoryStatus.Ok, rawText = transcript, refinedText = refined, wordCount = Stats.countWords(refined))
}

val HistoryEntry.canRetry: Boolean get() = audioPath != null && !mode.needsTheFieldItEdited

private val VoiceMode.needsTheFieldItEdited: Boolean get() = this is VoiceMode.Rewrite

class HistoryRetrier(private val core: CoreGraph) {
    private val _running = MutableStateFlow<Set<Long>>(emptySet())
    val running: StateFlow<Set<Long>> = _running.asStateFlow()

    fun retry(entry: HistoryEntry, onDone: (ErrorKind?) -> Unit) {
        val path = entry.audioPath ?: return
        if (!entry.canRetry || entry.id in _running.value) return
        _running.update { it + entry.id }
        core.scope.launch {
            val error = try {
                val wav = withContext(Dispatchers.IO) { File(path).readBytes() }
                val settings = core.settingsRepository.current()
                val updated = redo(entry, wav, core.gateway(), settings, core.dictionary.termList())
                core.history.update(updated)
                ErrorKind.Silent.takeIf { updated.status == HistoryStatus.Silent }
            } catch (e: GatewayException) {
                e.kind
            } catch (_: IOException) {
                ErrorKind.AudioFailed
            }
            _running.update { it - entry.id }
            onDone(error)
        }
    }
}
