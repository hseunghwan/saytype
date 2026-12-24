package com.saytype.android.core.text

import com.saytype.android.core.session.RewriteScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorContextTest {
    private fun context(before: String, selected: String, after: String) =
        EditorContext.of(before, after, selected, "com.example", ImeAction.Send)

    @Test
    fun scopesPickTheRightText() {
        val c = context("Intro line\nSecond pa", "ra", "graph here\nOutro")
        assertEquals("ra", c.textFor(RewriteScope.Selection))
        assertEquals("Second paragraph here", c.textFor(RewriteScope.Paragraph))
        assertEquals("Intro line\nSecond paragraph here\nOutro", c.textFor(RewriteScope.All))
    }

    @Test
    fun paragraphWithoutNewlinesIsTheWholeField() {
        assertEquals("one line", context("one ", "", "line").textFor(RewriteScope.Paragraph))
    }

    @Test
    fun cursorRightAfterNewlineSelectsTheLineItIsOn() {
        val c = context("first\n", "", "second\nthird")
        assertEquals("second", c.textFor(RewriteScope.Paragraph))
    }

    @Test
    fun eachSideIsCappedAt1000CharsNearestTheCursor() {
        val c = context("a".repeat(1500) + "B", "", "C" + "d".repeat(1500))
        assertEquals(1000, c.before.length)
        assertTrue(c.before.endsWith("B"))
        assertEquals(1000, c.after.length)
        assertTrue(c.after.startsWith("C"))
    }

    @Test
    fun emptyOnlyWhenNothingIsAroundTheCursor() {
        assertTrue(context("", "", "").isEmpty)
        assertFalse(context("", "", "x").isEmpty)
    }
}
