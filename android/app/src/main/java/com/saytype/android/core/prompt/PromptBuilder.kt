package com.saytype.android.core.prompt

import com.saytype.android.core.gateway.ChatMessage
import com.saytype.android.core.gateway.Role
import com.saytype.android.core.language.LanguageCode
import com.saytype.android.core.language.LanguageVariant
import com.saytype.android.core.session.VoiceMode
import com.saytype.android.core.text.EditorContext
import java.util.Locale

object PromptBuilder {
    private val EDITED_TEXT = Regex("<edited_text>(.*?)</edited_text>", RegexOption.DOT_MATCHES_ALL)
    private const val MAX_TERM_CHARS = 120
    private const val MAX_STT_PROMPT_CHARS = 600

    fun messages(
        mode: VoiceMode,
        transcript: String,
        context: EditorContext,
        dictionary: List<String>,
        variants: Set<LanguageVariant> = emptySet(),
    ): List<ChatMessage> {
        val selected = (mode as? VoiceMode.Rewrite)?.let { context.textFor(it.scope) }.orEmpty()
        val hasSelection = selected.isNotBlank()
        return listOfNotNull(
            ChatMessage(Role.System, systemPrompt(mode, dictionary, variants)),
            if (hasSelection) ChatMessage(Role.User, "<selected_text>\n$selected\n</selected_text>") else null,
            ChatMessage(Role.User, "<transcription>\n$transcript\n</transcription>" + closing(mode, variants)),
        )
    }

    /** The text to put in the field. Blank when an edit reply has no tagged result, so stray wording never replaces the user's text. */
    fun readReply(mode: VoiceMode, reply: String): String = when (mode) {
        is VoiceMode.Rewrite -> EDITED_TEXT.findAll(reply).lastOrNull()?.groupValues?.get(1)?.trim().orEmpty()
        VoiceMode.Dictation, is VoiceMode.Translation, VoiceMode.HelpMeWrite -> reply
    }

    fun systemPrompt(
        mode: VoiceMode,
        dictionary: List<String>,
        variants: Set<LanguageVariant> = emptySet(),
    ): String = when (mode) {
        VoiceMode.Dictation -> TaskPrompts.DICTATE + dictionarySection(dictionary) + variantSection(variants)
        is VoiceMode.Translation -> TaskPrompts.translate(targetName(mode.target, variants)) + dictionarySection(dictionary)
        is VoiceMode.Rewrite -> TaskPrompts.REWRITE + dictionarySection(dictionary) + variantSection(variants)
        VoiceMode.HelpMeWrite -> TaskPrompts.DRAFT + dictionarySection(dictionary) + variantSection(variants)
    }

    private fun closing(mode: VoiceMode, variants: Set<LanguageVariant>): String = when (mode) {
        VoiceMode.Dictation -> ""
        is VoiceMode.Translation -> "\n\n" + TaskPrompts.closing(targetName(mode.target, variants))
        is VoiceMode.Rewrite -> "\n\n" + TaskPrompts.CLOSING_REWRITE
        VoiceMode.HelpMeWrite -> "\n\n" + TaskPrompts.CLOSING_DRAFT
    }

    fun sttPrompt(dictionary: List<String>): String? {
        val terms = dictionary.mapNotNull(::sanitize).distinct()
        val joined = StringBuilder()
        for (term in terms) {
            val next = if (joined.isEmpty()) term else ", $term"
            if (joined.length + next.length > MAX_STT_PROMPT_CHARS) break
            joined.append(next)
        }
        return joined.toString().ifEmpty { null }
    }

    private fun dictionarySection(dictionary: List<String>): String {
        val terms = dictionary.mapNotNull(::sanitize)
        if (terms.isEmpty()) return ""
        return PromptTexts.DICTIONARY_HEADER + terms.joinToString("") { "\n- \"$it\"" }
    }

    private fun variantSection(variants: Set<LanguageVariant>): String {
        val labels = LanguageVariant.entries.filter { it in variants }.map { it.label }
        if (labels.isEmpty()) return ""
        return PromptTexts.VARIANTS_HEAD + labels.joinToString("; ") + PromptTexts.VARIANTS_TAIL
    }

    private fun targetName(target: LanguageCode, variants: Set<LanguageVariant>): String {
        val variant = LanguageVariant.entries.firstOrNull { it.code == target.value }
            ?: LanguageVariant.entries.firstOrNull { it in variants && it.base == target.value }
        return variant?.label
            ?: PromptTexts.LANGUAGE_NAMES[target.value]
            ?: Locale.forLanguageTag(target.value).getDisplayName(Locale.ENGLISH)
    }

    private fun sanitize(term: String): String? = term
        .replace("\"", "")
        .replace('\r', ' ')
        .replace('\n', ' ')
        .replace("\u0000", "")
        .trim()
        .take(MAX_TERM_CHARS)
        .ifEmpty { null }
}
