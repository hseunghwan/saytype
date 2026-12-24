package com.saytype.android.bubble

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import androidx.annotation.RequiresApi
import com.saytype.android.core.session.RewriteScope
import com.saytype.android.core.text.EditorContext
import com.saytype.android.core.text.ImeAction
import com.saytype.android.core.text.TextTarget

class FieldTarget(
    private val service: AccessibilityService,
    private val reader: FocusReader,
    private val node: AccessibilityNodeInfo,
    private val onInsert: (text: String, delivered: Boolean) -> Unit,
) : TextTarget {
    private val packageName = node.packageName?.toString()
    private var lastEdit: FieldEdit? = null
    private var undone: FieldEdit? = null

    override fun context(): EditorContext {
        val action = reader.editorFor(node)?.let { ImeAction.fromImeOptions(it.imeOptions) } ?: ImeAction.Unspecified
        return read().context(packageName, action)
    }

    override fun insert(text: String): Boolean {
        val delivered = reader.holdsFocus(node) && edit(text)
        onInsert(text, delivered)
        return delivered
    }

    override fun replace(scope: RewriteScope, text: String): Boolean =
        reader.holdsFocus(node) && writeNode(readNode().replace(scope, text))

    override fun undoLast(): Boolean {
        val edit = lastEdit ?: return false
        if (!reader.holdsFocus(node) || !(undoInEditor(edit) || undoInNode(edit))) return false
        lastEdit = null
        undone = edit
        return true
    }

    override fun redo(): Boolean {
        val edit = undone ?: return false
        return reader.holdsFocus(node) && edit(edit.inserted)
    }

    private fun edit(text: String): Boolean {
        val replaced = read().selected
        if (!commitInEditor(text) && !writeNode(readNode().insert(text))) return false
        lastEdit = FieldEdit(text, replaced)
        undone = null
        return true
    }

    private fun read(): FieldText = readEditor(EditorContext.MAX_SIDE) ?: readNode()

    private fun readNode(): FieldText {
        node.refresh()
        return FieldText.of(node.text, node.hintText, node.isShowingHintText, node.textSelectionStart, node.textSelectionEnd)
    }

    private fun writeNode(next: FieldText): Boolean {
        val text = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, next.text) }
        if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, text)) return false
        val caret = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, next.start)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, next.end)
        }
        node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, caret)
        return true
    }

    private fun undoInNode(edit: FieldEdit) = readNode().undo(edit)?.let(::writeNode) ?: false

    private fun readEditor(side: Int): FieldText? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val around = connection()?.getSurroundingText(side, side, 0) ?: return null
        return FieldText.of(around.text, null, false, around.selectionStart, around.selectionEnd)
    }

    private fun commitInEditor(text: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val connection = connection() ?: return false
        val before = readEditor(EditorContext.MAX_SIDE)
        connection.commitText(text, 1, null)
        return before == null || readEditor(EditorContext.MAX_SIDE) != before
    }

    private fun undoInEditor(edit: FieldEdit): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val connection = connection() ?: return false
        readEditor(edit.inserted.length)?.undo(edit) ?: return false
        connection.deleteSurroundingText(edit.inserted.length, 0)
        if (edit.replaced.isNotEmpty()) connection.commitText(edit.replaced, 1, null)
        return true
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun connection(): InputMethod.AccessibilityInputConnection? =
        if (packageName == service.packageName || reader.editorFor(node) == null) null else service.inputMethod?.currentInputConnection
}
