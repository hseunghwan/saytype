package com.saytype.android.keyboard

import java.text.BreakIterator

object Graphemes {
    const val LOOKBACK = 64

    fun lastLength(text: String): Int {
        val breaks = BreakIterator.getCharacterInstance()
        breaks.setText(text)
        val end = breaks.last()
        val start = breaks.previous()
        return if (start == BreakIterator.DONE) end else end - start
    }
}
