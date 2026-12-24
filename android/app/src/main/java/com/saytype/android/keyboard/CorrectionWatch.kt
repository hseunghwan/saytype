package com.saytype.android.keyboard

class CorrectionWatch(
    private val clock: () -> Long,
    private val learn: (inserted: String, edited: String) -> Unit,
) {
    private class Watched(val traits: FieldTraits, val inserted: String, val since: Long, var settled: String, var seen: String)

    private var watched: Watched? = null

    fun begin(traits: FieldTraits, inserted: String, fieldText: String) {
        settle()
        watched = Watched(traits, inserted, clock(), settled = fieldText, seen = fieldText)
    }

    fun observe(traits: FieldTraits, fieldText: String) {
        watched?.takeIf { it.traits == traits && fieldText.isNotEmpty() }?.seen = fieldText
    }

    fun settle() {
        val current = watched ?: return
        if (clock() - current.since > MAX_AGE_MS) {
            watched = null
        } else if (current.seen != current.settled) {
            current.settled = current.seen
            learn(current.inserted, current.seen)
        }
    }

    fun drop() {
        watched = null
    }

    companion object {
        const val MAX_AGE_MS = 10 * 60_000L
    }
}
