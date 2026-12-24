package com.saytype.android.app.dictionary

import com.saytype.android.core.storage.DictionaryTerm
import com.saytype.android.core.storage.TermSource

enum class DictionaryFilter(val source: TermSource?) {
    All(null), Auto(TermSource.Auto), Manual(TermSource.Manual);

    fun apply(terms: List<DictionaryTerm>, query: String): List<DictionaryTerm> {
        val needle = query.trim()
        return terms.filter { (source == null || it.source == source) && it.term.contains(needle, ignoreCase = true) }
    }
}

enum class TermProblem {
    Empty, TooLong, Duplicate;

    companion object {
        const val MAX_LENGTH = 120

        fun of(raw: String, editing: DictionaryTerm?, terms: List<DictionaryTerm>): TermProblem? {
            val term = raw.trim()
            return when {
                term.isEmpty() -> Empty
                term.length > MAX_LENGTH -> TooLong
                terms.any { it.term == term && it.id != editing?.id } -> Duplicate
                else -> null
            }
        }
    }
}
