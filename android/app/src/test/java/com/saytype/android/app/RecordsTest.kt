package com.saytype.android.app

import com.saytype.android.AppLink
import com.saytype.android.app.dictionary.DictionaryFilter
import com.saytype.android.app.dictionary.TermProblem
import com.saytype.android.app.history.HistoryDay
import com.saytype.android.app.history.canRetry
import com.saytype.android.app.history.redo
import com.saytype.android.core.gateway.ChatMessage
import com.saytype.android.core.gateway.Gateway
import com.saytype.android.core.gateway.GatewayException
import com.saytype.android.core.gateway.ServerHealth
import com.saytype.android.core.language.LanguageCode
import com.saytype.android.core.session.ErrorKind
import com.saytype.android.core.session.RewriteScope
import com.saytype.android.core.session.VoiceMode
import com.saytype.android.core.settings.Settings
import com.saytype.android.core.storage.DictionaryTerm
import com.saytype.android.core.storage.HistoryEntry
import com.saytype.android.core.storage.HistoryStatus
import com.saytype.android.core.storage.TermSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class RecordsTest {
    private val seoul = ZoneId.of("Asia/Seoul")

    private fun entry(at: String = "2026-12-24T10:00", mode: VoiceMode = VoiceMode.Dictation) = HistoryEntry(
        createdAt = LocalDateTime.parse(at).atZone(seoul).toInstant().toEpochMilli(),
        mode = mode,
        rawText = "",
        refinedText = "",
        audioPath = "a.wav",
        status = HistoryStatus.Failed,
        durationMs = 1_000,
        wordCount = 0,
        appPackage = null,
    )

    @Test
    fun historyIsGroupedByLocalDayNewestFirst() {
        val days = HistoryDay.group(
            listOf(entry("2026-12-20T09:00"), entry("2026-12-24T00:01"), entry("2026-12-23T23:59"), entry("2026-12-24T18:00")),
            LocalDate.parse("2026-12-24"),
            seoul,
        )
        assertEquals(listOf(HistoryDay.Label.Today, HistoryDay.Label.Yesterday, HistoryDay.Label.Date), days.map { it.label })
        assertEquals(listOf(entry("2026-12-24T18:00"), entry("2026-12-24T00:01")), days.first().entries)
        assertEquals(LocalDate.parse("2026-12-20"), days.last().date)
    }

    private class FakeGateway(private val heard: String, private val answer: String?) : Gateway {
        override suspend fun health() = ServerHealth(null, null, null)

        override suspend fun models() = emptyList<String>()

        override suspend fun transcribe(wav: ByteArray, language: LanguageCode?, prompt: String?) = heard

        override fun chat(messages: List<ChatMessage>): Flow<String> =
            flow { emit(answer ?: throw GatewayException(ErrorKind.Timeout, "slow")) }
    }

    private fun retry(mode: VoiceMode, heard: String, answer: String?, settings: Settings = Settings()) = runBlocking {
        redo(entry(mode = mode), ByteArray(0), FakeGateway(heard, answer), settings, emptyList())
    }

    @Test
    fun retryRunsTheSameFeatureAgain() {
        val done = retry(VoiceMode.Dictation, "um hello there", "Hello there.")
        assertEquals(listOf(HistoryStatus.Ok, "um hello there", "Hello there.", 2), listOf(done.status, done.rawText, done.refinedText, done.wordCount))
        assertEquals("um hello", retry(VoiceMode.Dictation, "um hello", "x", Settings(polishEnabled = false)).refinedText)
        assertEquals("um hello", retry(VoiceMode.Dictation, "um hello", null).refinedText)
        assertEquals(HistoryStatus.Silent, retry(VoiceMode.Dictation, "", "x").status)
    }

    @Test
    fun anEditCannotBeRedoneFromHistory() {
        val edit = entry(mode = VoiceMode.Rewrite(RewriteScope.All)).copy(status = HistoryStatus.Ok, rawText = "make it short", refinedText = "Short.")
        assertEquals(false, edit.canRetry)
        assertEquals(edit, runBlocking { redo(edit, ByteArray(0), FakeGateway("make it short", "x"), Settings(), emptyList()) })
        assertEquals(true, entry(mode = VoiceMode.HelpMeWrite).canRetry)
        assertEquals(false, entry().copy(audioPath = null).canRetry)
    }

    @Test
    fun aFailedTranslationStaysFailed() {
        val error = assertThrows(GatewayException::class.java) { retry(VoiceMode.Translation(LanguageCode("ja")), "hello", null) }
        assertEquals(ErrorKind.Timeout, error.kind)
    }

    private val terms = listOf(
        DictionaryTerm(1, "Kubernetes", TermSource.Manual, 1),
        DictionaryTerm(2, "김하늘", TermSource.Auto, 2),
        DictionaryTerm(3, "Kustomize", TermSource.Auto, 3),
    )

    @Test
    fun dictionaryFiltersCombineWithSearch() {
        assertEquals(listOf(1L, 3L), DictionaryFilter.All.apply(terms, " ku ").map { it.id })
        assertEquals(listOf(3L), DictionaryFilter.Auto.apply(terms, "ku").map { it.id })
        assertEquals(listOf(1L), DictionaryFilter.Manual.apply(terms, "").map { it.id })
    }

    @Test
    fun wordsAreCheckedBeforeSaving() {
        assertEquals(TermProblem.Empty, TermProblem.of(" ", null, terms))
        assertEquals(TermProblem.TooLong, TermProblem.of("a".repeat(121), null, terms))
        assertEquals(TermProblem.Duplicate, TermProblem.of("Kubernetes ", null, terms))
        assertEquals(null, TermProblem.of("Kubernetes", terms.first(), terms))
    }

    @Test
    fun linksOpenTheirScreens() {
        assertEquals(DeepLink.ToTab(Tab.Server), DeepLink.parse("saytype", "server"))
        assertEquals(DeepLink.ToPage(Page.BubbleSetup), DeepLink.parse("saytype", "bubble-setup"))
        assertEquals(null, DeepLink.parse("saytype", "account"))
        assertEquals(null, DeepLink.parse("https", "server"))
    }

    @Test
    fun linksTheKeyboardAndBubbleSendOpenTheirScreens() {
        assertEquals(DeepLink.ToPage(Page.Microphone), DeepLink.parse("saytype", "microphone"))
        assertEquals(DeepLink.ToPage(Page.TranslationTargets), DeepLink.parse("saytype", "translation-targets"))
        AppLink.entries.forEach { assertEquals(DeepLink.to(it), DeepLink.parse(AppLink.SCHEME, it.host)) }
    }

    @Test
    fun settingsEntriesOpenTheirScreens() {
        assertEquals(DeepLink.ToPage(Page.BubbleSetup), DeepLink.parse(null, null, "com.saytype.android.app.BubbleSettings"))
        assertEquals(DeepLink.ToPage(Page.Settings), DeepLink.parse(null, null, "com.saytype.android.app.KeyboardSettings"))
        assertEquals(null, DeepLink.parse(null, null, "com.saytype.android.app.MainActivity"))
    }
}
