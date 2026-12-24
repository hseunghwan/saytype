package com.saytype.android.core.session

import com.saytype.android.core.audio.AudioRecorder
import com.saytype.android.core.gateway.ChatMessage
import com.saytype.android.core.gateway.Gateway
import com.saytype.android.core.gateway.GatewayException
import com.saytype.android.core.gateway.ServerHealth
import com.saytype.android.core.language.LanguageCode
import com.saytype.android.core.settings.Settings
import com.saytype.android.core.storage.DictionaryDao
import com.saytype.android.core.storage.DictionaryRepository
import com.saytype.android.core.storage.DictionaryTerm
import com.saytype.android.core.storage.HistoryDao
import com.saytype.android.core.storage.HistoryEntry
import com.saytype.android.core.storage.HistoryRepository
import com.saytype.android.core.storage.HistoryStatus
import com.saytype.android.core.text.EditorContext
import com.saytype.android.core.text.ImeAction
import com.saytype.android.core.text.TextTarget
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceSessionControllerTest {
    private class FakeRecorder : AudioRecorder {
        override val levels = MutableStateFlow(FloatArray(5))

        override suspend fun start() = Unit

        override suspend fun stop() = AudioClip(File.createTempFile("clip", ".wav").apply { writeBytes(ByteArray(64)) }.path, 2_000)

        override fun discard() = Unit
    }

    private class FakeGateway(val transcript: String, val reply: () -> String) : Gateway {
        val chats = mutableListOf<List<ChatMessage>>()
        var language: LanguageCode? = null
        var prompt: String? = null

        override suspend fun health() = ServerHealth(null, null, null)

        override suspend fun models() = emptyList<String>()

        override suspend fun transcribe(wav: ByteArray, language: LanguageCode?, prompt: String?): String {
            this.language = language
            this.prompt = prompt
            return transcript
        }

        override fun chat(messages: List<ChatMessage>): Flow<String> {
            chats += messages
            return flow { emit(reply()) }
        }
    }

    private class FakeTarget(private val context: EditorContext) : TextTarget {
        val inserted = mutableListOf<String>()
        val replaced = mutableListOf<Pair<RewriteScope, String>>()

        override fun context() = context

        override fun insert(text: String) = inserted.add(text)

        override fun replace(scope: RewriteScope, text: String) = replaced.add(scope to text)

        override fun undoLast() = false

        override fun redo() = false
    }

    private class MemoryHistory : HistoryDao {
        val rows = mutableListOf<HistoryEntry>()

        override fun observeAll() = flowOf(rows.toList())

        override suspend fun get(id: Long) = rows.firstOrNull { it.id == id }

        override suspend fun insert(entry: HistoryEntry): Long {
            rows += entry
            return rows.size.toLong()
        }

        override suspend fun update(entry: HistoryEntry) = Unit

        override suspend fun delete(entry: HistoryEntry) = Unit

        override suspend fun olderThan(cutoff: Long) = emptyList<HistoryEntry>()

        override suspend fun deleteOlderThan(cutoff: Long) = Unit
    }

    private class MemoryDictionary(private val words: List<String>) : DictionaryDao {
        override fun observeAll() = flowOf(emptyList<DictionaryTerm>())

        override suspend fun terms() = words

        override suspend fun insert(term: DictionaryTerm) = 0L

        override suspend fun update(term: DictionaryTerm) = Unit

        override suspend fun delete(ids: List<Long>) = Unit
    }

    private val history = MemoryHistory()
    private var now = 0L

    private fun TestScope.controller(gateway: Gateway, settings: Settings = Settings()) = VoiceSessionController(
        scope = backgroundScope,
        recorder = FakeRecorder(),
        settings = MutableStateFlow(settings),
        gateway = { gateway },
        history = HistoryRepository(history),
        dictionary = DictionaryRepository(MemoryDictionary(listOf("SayType"))),
        clock = { now },
        io = StandardTestDispatcher(testScheduler),
    )

    private fun TestScope.talk(controller: VoiceSessionController, target: TextTarget, mode: VoiceMode) {
        controller.start(target, mode, Interaction.Tap)
        runCurrent()
        now = 3_000
        controller.start(target, mode, Interaction.Tap)
        runCurrent()
    }

    @Test
    fun dictationInsertsPolishedTextSavesHistoryAndResets() = runTest {
        val gateway = FakeGateway("um hello there") { " Hello there. " }
        val controller = controller(gateway, Settings(recognitionLanguage = LanguageCode("ko")))
        val target = FakeTarget(EditorContext.of("", "", "", "com.chat", ImeAction.Send))

        talk(controller, target, VoiceMode.Dictation)

        assertEquals(listOf("Hello there."), target.inserted)
        assertEquals(LanguageCode("ko"), gateway.language)
        assertEquals("SayType", gateway.prompt)
        assertTrue(controller.state.value is SessionState.Success)
        val row = history.rows.single()
        assertEquals(HistoryStatus.Ok, row.status)
        assertEquals("um hello there", row.rawText)
        assertEquals("Hello there.", row.refinedText)
        assertEquals("com.chat", row.appPackage)
        assertEquals(2, row.wordCount)
        advanceTimeBy(3_001)
        assertEquals(SessionState.Idle, controller.state.value)
    }

    @Test
    fun onlyTheViewThatStartedARecordingCanFinishItThatWay() = runTest {
        val gateway = FakeGateway("hello there") { "Hello there." }
        val controller = controller(gateway)
        val keyboard = FakeTarget(EditorContext.Empty)
        controller.start(keyboard, VoiceMode.Dictation, Interaction.Tap)
        runCurrent()
        now = 3_000

        controller.stopFor(FakeTarget(EditorContext.Empty))
        runCurrent()
        assertTrue(controller.state.value is SessionState.Recording)

        controller.stopFor(keyboard)
        runCurrent()
        assertEquals(listOf("Hello there."), keyboard.inserted)
    }

    @Test
    fun polishFailureInDictationInsertsTheRawTranscript() = runTest {
        val gateway = FakeGateway("hello there") { throw GatewayException(ErrorKind.Timeout, "slow") }
        val controller = controller(gateway)
        val target = FakeTarget(EditorContext.Empty)

        talk(controller, target, VoiceMode.Dictation)

        assertEquals(listOf("hello there"), target.inserted)
    }

    @Test
    fun rewriteSendsTheParagraphAndReplacesIt() = runTest {
        val gateway = FakeGateway("make it polite") { "<edited_text>Could you send it?</edited_text>" }
        val controller = controller(gateway)
        val target = FakeTarget(EditorContext.of("Hi.\nSend it", "", "", "com.mail", ImeAction.Unspecified))

        talk(controller, target, VoiceMode.Rewrite(RewriteScope.Paragraph))

        assertEquals("<selected_text>\nSend it\n</selected_text>", gateway.chats.single()[1].content)
        assertEquals(listOf(RewriteScope.Paragraph to "Could you send it?"), target.replaced)
        assertEquals(emptyList<String>(), target.inserted)
    }

    @Test
    fun anEditReplyWithoutAResultLeavesTheTextAlone() = runTest {
        val target = FakeTarget(EditorContext.of("", "", "river walk", "com.chat", ImeAction.Send))
        val controller = controller(FakeGateway("make it a museum visit") { "river walk → museum visit" })

        talk(controller, target, VoiceMode.Rewrite(RewriteScope.Selection))

        assertTrue(target.replaced.isEmpty())
        assertTrue(controller.state.value is SessionState.Error)
    }
}
