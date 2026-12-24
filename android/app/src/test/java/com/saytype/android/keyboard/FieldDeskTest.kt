package com.saytype.android.keyboard

import android.text.InputType
import com.saytype.android.core.session.RewriteScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FieldDeskTest {
    private class FakeEditor(var text: String = "", var from: Int = text.length, var to: Int = from) : Editor {
        var connected = true

        override fun before(maxChars: Int) = if (connected) text.substring(0, from).takeLast(maxChars) else null

        override fun after(maxChars: Int) = text.substring(to).take(maxChars)

        override fun selected() = text.substring(from, to)

        override fun selectionStart() = from

        override fun select(start: Int, end: Int): Boolean {
            if (start < 0 || end > text.length) return false
            from = start
            to = end
            return true
        }

        override fun commit(text: String): Boolean {
            if (!connected) return true
            this.text = this.text.replaceRange(from, to, text)
            from += text.length
            to = from
            return true
        }

        override fun deleteBefore(chars: Int): Boolean {
            text = text.removeRange(from - chars, from)
            from -= chars
            to = from
            return true
        }
    }

    private val learned = mutableListOf<Pair<String, String>>()
    private val desk = FieldDesk(CorrectionWatch({ 0L }) { inserted, edited -> learned += inserted to edited })
    private val note = FieldTraits("app", fieldId = 7, inputType = InputType.TYPE_CLASS_TEXT, imeOptions = 0)
    private val composeNote = note.copy(fieldId = -1)

    private fun open(editor: Editor, traits: FieldTraits = note, restarting: Boolean = false) = desk.open(traits, editor, restarting)

    private fun dictate(): FieldTarget = desk.target(learns = true)!!.also { it.context() }

    @Test
    fun insertsAtTheCursorAndOffersUndo() {
        val editor = FakeEditor("Hello  world", from = 6)
        open(editor)
        assertTrue(dictate().insert("big"))
        assertEquals("Hello big world", editor.text)
        assertTrue(desk.undo())
        assertEquals("Hello  world", editor.text)
        assertTrue(desk.redo())
        assertEquals("Hello big world", editor.text)
    }

    @Test
    fun undoRestoresASelectionThatDictationReplaced() {
        val editor = FakeEditor("one two three", from = 4, to = 7)
        open(editor)
        dictate().insert("2")
        assertEquals("one 2 three", editor.text)
        desk.undo()
        assertEquals("one two three", editor.text)
    }

    @Test
    fun undoStillWorksAfterTypingBehindTheInsertion() {
        val editor = FakeEditor("")
        open(editor)
        dictate().insert("Hello")
        editor.commit(" @")
        assertTrue(desk.undo())
        assertEquals(" @", editor.text)
    }

    @Test
    fun undoRefusesWhenTheInsertedTextWasEdited() {
        val editor = FakeEditor("")
        open(editor)
        dictate().insert("Hello")
        editor.deleteBefore(1)
        assertFalse(desk.undo())
        assertEquals("Hell", editor.text)
        assertEquals(EditHistory.Empty, desk.history.value)
    }

    @Test
    fun holdsTextWhenAnotherFieldHasFocus() {
        open(FakeEditor(""))
        val target = dictate()
        val other = FakeEditor("")
        open(other)
        assertFalse(target.insert("secret"))
        assertEquals("", other.text)
        assertEquals("secret", desk.held.value?.text)
    }

    @Test
    fun holdsTextWhenARestartMayMeanAnotherComposeField() {
        open(FakeEditor(""), composeNote)
        val target = dictate()
        val other = FakeEditor("")
        open(other, composeNote, restarting = true)
        assertFalse(target.insert("secret"))
        assertEquals("", other.text)
    }

    @Test
    fun aRestartOfAPlainViewIsTheSameField() {
        open(FakeEditor(""))
        val target = dictate()
        val restarted = FakeEditor("")
        open(restarted, restarting = true)
        assertTrue(target.insert("text"))
        assertEquals("text", restarted.text)
    }

    @Test
    fun holdsTextWhenTheConnectionDied() {
        val editor = FakeEditor("abc")
        open(editor)
        val target = dictate()
        editor.connected = false
        assertFalse(target.insert("text"))
        assertEquals("text", desk.held.value?.text)
    }

    @Test
    fun deliversHeldTextWhenTheSameFieldReturns() {
        val before = "Dear Ms. Kim, "
        open(FakeEditor(before))
        val target = dictate()
        desk.close()
        assertFalse(target.insert("thank you."))
        val other = FakeEditor("Dear Mr. Lee, ")
        open(other)
        desk.resumeHeld()
        assertEquals("Dear Mr. Lee, ", other.text)
        val returned = FakeEditor(before)
        open(returned)
        desk.resumeHeld()
        assertEquals("Dear Ms. Kim, thank you.", returned.text)
        assertNull(desk.held.value)
    }

    @Test
    fun shortTextIsNotEnoughProofOfTheSameField() {
        open(FakeEditor("1"))
        val target = dictate()
        desk.close()
        target.insert("2")
        val lookalike = FakeEditor("1")
        open(lookalike)
        desk.resumeHeld()
        assertEquals("1", lookalike.text)
    }

    @Test
    fun theUserCanInsertHeldTextAnywhereExceptPasswords() {
        open(FakeEditor(""))
        val target = dictate()
        desk.close()
        target.insert("kept")
        val password = FakeEditor("")
        open(password, note.copy(inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertFalse(desk.insertHeld())
        assertEquals("", password.text)
        val other = FakeEditor("> ")
        open(other)
        assertTrue(desk.insertHeld())
        assertEquals("> kept", other.text)
    }

    @Test
    fun replacesOnlyTheParagraphWithTheCursor() {
        val editor = FakeEditor("first\nsecond\nthird", from = 8)
        open(editor)
        assertTrue(dictate().replace(RewriteScope.Paragraph, "2nd"))
        assertEquals("first\n2nd\nthird", editor.text)
        desk.undo()
        assertEquals("first\nsecond\nthird", editor.text)
    }

    @Test
    fun replacesTheSelectionEvenAfterTheCursorMoved() {
        val editor = FakeEditor("keep this please", from = 5, to = 9)
        open(editor)
        val target = dictate()
        editor.select(0, 0)
        assertTrue(target.replace(RewriteScope.Selection, "that"))
        assertEquals("keep that please", editor.text)
    }

    @Test
    fun replacesOnlyTheWindowThatWasSent() {
        val editor = FakeEditor("a".repeat(1_500) + "b".repeat(1_500), from = 1_500)
        open(editor)
        val target = dictate()
        assertTrue(target.isPartial)
        assertTrue(target.replace(RewriteScope.All, "-"))
        assertEquals("a".repeat(500) + "-" + "b".repeat(500), editor.text)
    }

    @Test
    fun holdsTheRewriteWhenTheTextChangedMeanwhile() {
        val editor = FakeEditor("old text")
        open(editor)
        val target = dictate()
        editor.commit("!")
        assertFalse(target.replace(RewriteScope.All, "new text"))
        assertEquals("old text!", editor.text)
        assertEquals("new text", desk.held.value?.text)
    }

    @Test
    fun passwordFieldsGetNoTarget() {
        open(FakeEditor(""), note.copy(inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
        assertNull(desk.target(learns = true))
    }

    @Test
    fun editsAfterDictationReachTheLearnerWhenTheFieldCloses() {
        val editor = FakeEditor("")
        open(editor)
        dictate().insert("Lunch with Jon Smyth")
        editor.deleteBefore(5)
        editor.commit("Smith")
        desk.settleEdits()
        assertEquals(listOf("Lunch with Jon Smyth" to "Lunch with Jon Smith"), learned)
    }

    @Test
    fun editsMadeWithAnotherKeyboardAreSeenOnReturn() {
        val editor = FakeEditor("")
        open(editor)
        dictate().insert("Lunch with Jon Smyth")
        desk.close()
        open(FakeEditor("Lunch with John Smyth"))
        desk.settleEdits()
        assertEquals(listOf("Lunch with Jon Smyth" to "Lunch with John Smyth"), learned)
    }

    @Test
    fun incognitoFieldsAndUndoneTextTeachNothing() {
        val private = FakeEditor("")
        open(private, note.copy(imeOptions = 0x1000000))
        dictate().insert("Jon Smyth")
        private.commit("e")
        desk.settleEdits()
        val undone = FakeEditor("")
        open(undone)
        dictate().insert("Jon Smyth")
        desk.undo()
        desk.settleEdits()
        assertEquals(emptyList<Pair<String, String>>(), learned)
    }
}
