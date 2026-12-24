package com.saytype.android.core.dictionary

import com.saytype.android.core.gateway.ChatMessage
import com.saytype.android.core.gateway.Role

data class Correction(val original: String, val replacement: String)

object EditDiff {
    private val WORD = Regex("[\\p{L}\\p{N}]+(?:['’._\\-][\\p{L}\\p{N}]+)*")

    fun corrections(inserted: String, fieldText: String, maxWords: Int = 3): List<Correction> {
        val a = WORD.findAll(inserted).map { it.value }.toList()
        val b = WORD.findAll(fieldText).map { it.value }.toList()
        val matches = lcs(a, b)
        if (a.isEmpty() || matches.size * 2 < a.size) return emptyList()

        val found = mutableListOf<Correction>()
        fun gap(fromA: Int, toA: Int, fromB: Int, toB: Int) {
            val original = a.subList(fromA, toA)
            val replacement = b.subList(fromB, toB)
            if (original.isEmpty() || replacement.isEmpty() || original.size > maxWords || replacement.size > maxWords) return
            if (original == replacement) return
            found += Correction(original.joinToString(" "), replacement.joinToString(" "))
        }

        val (firstA, firstB) = matches.first()
        if (firstA > 0) gap(0, firstA, (firstB - firstA).coerceAtLeast(0), firstB)
        for (k in 1 until matches.size) {
            val (prevA, prevB) = matches[k - 1]
            val (nextA, nextB) = matches[k]
            gap(prevA + 1, nextA, prevB + 1, nextB)
        }
        val (lastA, lastB) = matches.last()
        val trailing = a.size - lastA - 1
        if (trailing > 0) gap(lastA + 1, a.size, lastB + 1, minOf(b.size, lastB + 1 + trailing))

        return found.filter { it.replacement.any(Char::isLetter) }.distinct()
    }

    private fun lcs(a: List<String>, b: List<String>): List<Pair<Int, Int>> {
        val table = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.indices.reversed()) {
            for (j in b.indices.reversed()) {
                table[i][j] = if (a[i] == b[j]) table[i + 1][j + 1] + 1 else maxOf(table[i + 1][j], table[i][j + 1])
            }
        }
        val pairs = mutableListOf<Pair<Int, Int>>()
        var i = 0
        var j = 0
        while (i < a.size && j < b.size) {
            when {
                a[i] == b[j] -> pairs += (i++ to j++)
                table[i + 1][j] >= table[i][j + 1] -> i++
                else -> j++
            }
        }
        return pairs
    }
}

class DictionaryLearner(private val complete: suspend (List<ChatMessage>) -> String) {
    suspend fun learn(inserted: String, fieldText: String, known: Collection<String>): List<String> {
        val knownLower = known.map { it.lowercase() }.toSet()
        val candidates = EditDiff.corrections(inserted, fieldText)
            .filter { it.replacement.lowercase() !in knownLower }
            .take(MAX_CANDIDATES)
        if (candidates.isEmpty()) return emptyList()
        return parseConfirmed(complete(confirmMessages(candidates)), candidates)
    }

    companion object {
        private const val MAX_CANDIDATES = 10

        private const val CONFIRM_PROMPT = "You review corrections a user made right after dictating text by voice. " +
            "Each line shows what the speech recognizer wrote and what the user changed it to. " +
            "Pick the corrected words that a speech recognizer should learn: names of people, places, brands or products, " +
            "technical terms, acronyms, and words with an unusual spelling or capitalization. " +
            "Skip ordinary words, grammar or punctuation fixes, rewording, and changes of meaning. " +
            "Reply with each picked word exactly as the user wrote it, one per line, and nothing else. " +
            "If none qualify, reply with NONE."

        fun confirmMessages(candidates: List<Correction>): List<ChatMessage> = listOf(
            ChatMessage(Role.System, CONFIRM_PROMPT),
            ChatMessage(Role.User, candidates.joinToString("\n") { "\"${it.original}\" -> \"${it.replacement}\"" }),
        )

        fun parseConfirmed(reply: String, candidates: List<Correction>): List<String> {
            val allowed = candidates.map { it.replacement }.toSet()
            return reply.lines()
                .map { it.trim().trimStart('-', '*', '•', ' ').trim().trim('"', '“', '”', '\'') }
                .filter { it in allowed }
                .distinct()
        }
    }
}
