package com.saytype.android.core.gateway

import org.junit.Assert.assertEquals
import org.junit.Test

class ThinkFilterTest {
    private fun stream(vararg chunks: String): String {
        val filter = ThinkFilter()
        return chunks.joinToString("") { filter.feed(it) } + filter.finish()
    }

    @Test
    fun removesWholeBlocks() {
        assertEquals("a b", ThinkFilter.strip("a <think>x</think>b"))
        assertEquals("ac", ThinkFilter.strip("<think>1</think>a<think>2</think>c"))
    }

    @Test
    fun handlesTagsSplitAtEveryOffset() {
        val text = "Hi <think>secret</think>there"
        for (cut in 1 until text.length) {
            assertEquals("cut at $cut", "Hi there", stream(text.substring(0, cut), text.substring(cut)))
        }
    }

    @Test
    fun keepsTextThatOnlyLooksLikeATagStart() {
        assertEquals("a <thin", stream("a <thi", "n"))
        assertEquals("x < y", stream("x <", " y"))
    }

    @Test
    fun dropsAnUnterminatedBlock() {
        assertEquals("before ", stream("before <think>never closed"))
    }

    @Test
    fun emitsSafeTextBeforeTheStreamEnds() {
        val filter = ThinkFilter()
        assertEquals("Hello ", filter.feed("Hello <"))
        assertEquals("<b>", filter.feed("b>"))
    }
}
