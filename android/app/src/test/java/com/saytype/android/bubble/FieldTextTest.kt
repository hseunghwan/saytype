package com.saytype.android.bubble

import com.saytype.android.core.session.RewriteScope
import com.saytype.android.core.text.ImeAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FieldTextTest {
    private fun field(text: String, start: Int, end: Int = start, hint: String? = null, showingHint: Boolean = false) =
        FieldText.of(text, hint, showingHint, start, end)

    @Test
    fun insertsAtTheCursorAndMovesItAfterTheText() {
        assertEquals(FieldText("Hello big world", 9, 9), field("Hello world", 5).insert(" big"))
    }

    @Test
    fun insertReplacesTheSelectionInEitherDirection() {
        assertEquals(FieldText("Hello you", 9, 9), field("Hello world", 6, 11).insert("you"))
        assertEquals(FieldText("Hello you", 9, 9), field("Hello world", 11, 6).insert("you"))
    }

    @Test
    fun unknownSelectionAppends() {
        assertEquals(FieldText("Hello there", 11, 11), field("Hello", -1).insert(" there"))
        assertEquals(FieldText("Hello there", 11, 11), field("Hello", 40).insert(" there"))
    }

    @Test
    fun hintIsNotContent() {
        assertEquals("hi", field("Search", 0, showingHint = true).insert("hi").text)
        assertEquals("hi", field("Search", -1, hint = "Search").insert("hi").text)
        assertTrue(field("Search", 0, hint = "Search").context("app", ImeAction.Search).isEmpty)
    }

    @Test
    fun typedTextEqualToTheHintIsKept() {
        assertEquals("Searchhi", field("Search", 6, hint = "Search").insert("hi").text)
    }

    @Test
    fun undoRestoresWhatTheInsertionReplaced() {
        val inserted = field("Hello world", 6, 11).insert("you")
        assertEquals(FieldText("Hello world", 11, 11), inserted.undo(FieldEdit("you", "world")))
    }

    @Test
    fun undoRefusesOnceTheTextBeforeTheCursorChanged() {
        val edit = FieldEdit("you", "")
        assertNull(field("Hello you!", 10).undo(edit))
        assertNull(field("Hello you", 4).undo(edit))
        assertNull(field("you", 0, 3).undo(edit))
    }

    @Test
    fun contextSplitsAroundTheSelection() {
        val context = field("one two three", 4, 7).context("com.app", ImeAction.Send)
        assertEquals("one ", context.before)
        assertEquals("two", context.selected)
        assertEquals(" three", context.after)
        assertEquals("com.app", context.packageName)
    }

    @Test
    fun replaceTouchesOnlyItsScope() {
        val text = field("a\nbb cc\nd", 5, 7)
        assertEquals("a\nbb X\nd", text.replace(RewriteScope.Selection, "X").text)
        assertEquals("a\nX\nd", text.replace(RewriteScope.Paragraph, "X").text)
        assertEquals("X", text.replace(RewriteScope.All, "X").text)
    }

    @Test
    fun replaceAllKeepsTextTheModelNeverSaw() {
        val unseen = "u".repeat(50)
        val text = unseen + "a".repeat(1000) + "b".repeat(1000) + unseen
        assertEquals(unseen + "X" + unseen, field(text, 1050).replace(RewriteScope.All, "X").text)
    }
}
