package com.saytype.android.bubble

import com.saytype.android.core.session.RewriteScope
import com.saytype.android.core.text.EditorContext
import com.saytype.android.core.text.ImeAction

data class FieldText(val text: String, val start: Int, val end: Int) {
    val before: String get() = text.substring(0, start)
    val selected: String get() = text.substring(start, end)
    val after: String get() = text.substring(end)

    fun insert(value: String) = splice(start, end, value)

    fun replace(scope: RewriteScope, value: String): FieldText {
        val context = context(null, ImeAction.Unspecified)
        val origin = start - context.before.length
        return when (scope) {
            RewriteScope.Selection -> insert(value)
            RewriteScope.Paragraph -> context.paragraphBounds().let { (from, to) -> splice(origin + from, origin + to, value) }
            RewriteScope.All -> splice(origin, end + context.after.length, value)
        }
    }

    fun undo(edit: FieldEdit): FieldText? {
        val from = start - edit.inserted.length
        if (start != end || edit.inserted.isEmpty() || from < 0 || text.substring(from, start) != edit.inserted) return null
        return splice(from, start, edit.replaced)
    }

    fun context(packageName: String?, imeAction: ImeAction) = EditorContext.of(before, after, selected, packageName, imeAction)

    private fun splice(from: Int, to: Int, value: String): FieldText {
        val caret = from + value.length
        return FieldText(text.replaceRange(from, to, value), caret, caret)
    }

    companion object {
        val Empty = FieldText("", 0, 0)

        fun of(raw: CharSequence?, hint: CharSequence?, showingHint: Boolean, selectionStart: Int, selectionEnd: Int): FieldText {
            val text = raw?.toString().orEmpty()
            val unflaggedHint = !hint.isNullOrEmpty() && text == hint.toString() && selectionStart <= 0 && selectionEnd <= 0
            if (text.isEmpty() || showingHint || unflaggedHint) return Empty
            if (selectionStart !in 0..text.length || selectionEnd !in 0..text.length) return FieldText(text, text.length, text.length)
            return FieldText(text, minOf(selectionStart, selectionEnd), maxOf(selectionStart, selectionEnd))
        }
    }
}

data class FieldEdit(val inserted: String, val replaced: String)
