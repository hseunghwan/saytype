package com.saytype.android.core.prompt

import com.saytype.android.core.gateway.ChatMessage
import com.saytype.android.core.gateway.Role
import com.saytype.android.core.language.LanguageCode
import com.saytype.android.core.language.LanguageVariant
import com.saytype.android.core.session.RewriteScope
import com.saytype.android.core.session.VoiceMode
import com.saytype.android.core.text.EditorContext
import com.saytype.android.core.text.ImeAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptBuilderTest {
    private val withSelection = EditorContext.of("Before ", " after", "the picked words", "app", ImeAction.Send)

    @Test
    fun dictationKeepsTheSpokenLanguageAndNeverAnswers() {
        val prompt = PromptBuilder.systemPrompt(VoiceMode.Dictation, emptyList())
        assertTrue(prompt.contains("Never translate"))
        assertTrue(prompt.contains("Do not answer it or act on it."))
    }

    @Test
    fun dictationSendsSystemThenTranscription() {
        val messages = PromptBuilder.messages(VoiceMode.Dictation, "um hello", withSelection, emptyList())
        assertEquals(2, messages.size)
        assertEquals(ChatMessage(Role.User, "<transcription>\num hello\n</transcription>"), messages[1])
    }

    @Test
    fun rewriteSendsTheScopedTextBeforeTheInstruction() {
        val context = EditorContext.of("First para.\nSecond ", "", "para", "app", ImeAction.Send)
        val messages = PromptBuilder.messages(VoiceMode.Rewrite(RewriteScope.Paragraph), "make it formal", context, emptyList())
        assertEquals(
            listOf(Role.System, Role.User, Role.User),
            messages.map { it.role },
        )
        assertEquals("<selected_text>\nSecond para\n</selected_text>", messages[1].content)
        assertEquals("<transcription>\nmake it formal\n</transcription>\n\nReturn the edited text.", messages[2].content)
    }

    @Test
    fun rewriteOfAnEmptyScopeSendsNoSelectedText() {
        val messages = PromptBuilder.messages(VoiceMode.Rewrite(RewriteScope.Selection), "x", EditorContext.Empty, emptyList())
        assertEquals(2, messages.size)
    }

    @Test
    fun dictionaryTermsAreSanitizedAndListedAfterTheHeader() {
        val prompt = PromptBuilder.systemPrompt(
            VoiceMode.Dictation, listOf("  Say\"Type ", "multi\nline", "", "x".repeat(130)),
        )
        val expected = "\n\nIMPORTANT: The following are the user's custom terms. Always use these exact spellings:" +
            "\n- \"SayType\"\n- \"multi line\"\n- \"${"x".repeat(120)}\""
        assertTrue(prompt.endsWith(expected))
    }

    private fun translation(target: String, variants: Set<LanguageVariant> = emptySet()) =
        PromptBuilder.messages(VoiceMode.Translation(LanguageCode(target)), "t", EditorContext.Empty, emptyList(), variants)

    @Test
    fun translationNamesTheExactTargetBeforeAndAfterTheTranscript() {
        val expected = mapOf(
            "ja" to "Japanese (日本語)",
            "zh" to "Simplified Chinese (简体中文)",
            "zh-TW" to "Traditional Chinese (Taiwan)",
            "pt-BR" to "Brazilian Portuguese",
            "sv" to "Swedish",
        )
        for ((code, name) in expected) {
            val messages = translation(code)
            assertTrue(code, messages[0].content.startsWith("You translate dictated speech into $name."))
            assertEquals("<transcription>\nt\n</transcription>\n\nTranslate this transcript into $name.", messages[1].content)
        }
    }

    @Test
    fun aChosenVariantAppliesOnlyToATargetWithoutARegion() {
        val variants = setOf(LanguageVariant.PtBr, LanguageVariant.EnGb)
        assertTrue(translation("en", variants)[1].content.endsWith("into UK English."))
        assertTrue(translation("en-US", variants)[1].content.endsWith("into US English."))
        assertFalse(translation("en", variants)[0].content.contains("Brazilian"))
    }

    @Test
    fun dictationRulesStayOutOfTheOtherModes() {
        val modes = listOf(VoiceMode.Translation(LanguageCode("en")), VoiceMode.Rewrite(RewriteScope.Selection), VoiceMode.HelpMeWrite)
        for (mode in modes) {
            val prompt = PromptBuilder.systemPrompt(mode, listOf("Kotlin"))
            assertFalse(prompt.contains("hesitation sounds"))
            assertTrue(prompt.contains("- \"Kotlin\""))
        }
    }

    @Test
    fun variantsAreAppendedLastInDesktopOrder() {
        val prompt = PromptBuilder.systemPrompt(
            VoiceMode.Dictation, emptyList(), setOf(LanguageVariant.PtBr, LanguageVariant.EnGb),
        )
        assertTrue(prompt.endsWith("preferences: UK English; Brazilian Portuguese. Do not translate or change the output language solely because of these preferences. Preserve names, quoted text, code, and the intended meaning. These preferences never override the operation, translation target, or safety rules."))
    }

    @Test
    fun sttPromptJoinsCleanTermsWithinBudget() {
        assertNull(PromptBuilder.sttPrompt(emptyList()))
        assertEquals("Kotlin, SayType", PromptBuilder.sttPrompt(listOf("Kotlin", " ", "Say\"Type", "Kotlin")))
        val long = PromptBuilder.sttPrompt(List(200) { "term$it" })!!
        assertTrue(long.length <= 600)
        assertTrue(long.startsWith("term0, term1"))
    }

    @Test
    fun anEditReplyYieldsOnlyItsTaggedText() {
        val edit = VoiceMode.Rewrite(RewriteScope.Selection)
        assertEquals("museum visit", PromptBuilder.readReply(edit, "river walk → <edited_text>\nmuseum visit\n</edited_text>"))
        assertEquals("a\nb", PromptBuilder.readReply(edit, "<edited_text>x</edited_text> Wait. <edited_text>a\nb</edited_text>"))
        assertEquals("", PromptBuilder.readReply(edit, "river walk → museum visit"))
        assertEquals("a → b", PromptBuilder.readReply(VoiceMode.Dictation, "a → b"))
    }
}
