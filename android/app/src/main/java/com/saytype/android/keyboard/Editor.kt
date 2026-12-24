package com.saytype.android.keyboard

import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection

interface Editor {
    /** Null means the field no longer answers. */
    fun before(maxChars: Int): String?

    fun after(maxChars: Int): String

    fun selected(): String

    fun selectionStart(): Int?

    fun select(start: Int, end: Int): Boolean

    fun commit(text: String): Boolean

    fun deleteBefore(chars: Int): Boolean
}

class InputConnectionEditor(
    private val connection: InputConnection,
    private val reportedStart: () -> Int?,
) : Editor {
    override fun before(maxChars: Int) = connection.getTextBeforeCursor(maxChars, 0)?.toString()

    override fun after(maxChars: Int) = connection.getTextAfterCursor(maxChars, 0)?.toString().orEmpty()

    override fun selected() = connection.getSelectedText(0)?.toString().orEmpty()

    override fun selectionStart(): Int? =
        connection.getExtractedText(ExtractedTextRequest(), 0)
            ?.let { it.startOffset + minOf(it.selectionStart, it.selectionEnd) }
            ?.takeIf { it >= 0 }
            ?: reportedStart()

    override fun select(start: Int, end: Int) = batch { finishComposingText() && setSelection(start, end) }

    override fun commit(text: String) = batch { finishComposingText() && commitText(text, 1) }

    override fun deleteBefore(chars: Int) = batch { finishComposingText() && deleteSurroundingText(chars, 0) }

    private inline fun batch(edit: InputConnection.() -> Boolean): Boolean {
        connection.beginBatchEdit()
        return try {
            connection.edit()
        } finally {
            connection.endBatchEdit()
        }
    }
}
