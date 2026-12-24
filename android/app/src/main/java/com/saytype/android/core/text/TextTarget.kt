package com.saytype.android.core.text

import android.view.inputmethod.EditorInfo
import com.saytype.android.core.session.RewriteScope

enum class ImeAction {
    None, Go, Search, Send, Next, Done, Previous, Unspecified;

    companion object {
        fun fromImeOptions(imeOptions: Int): ImeAction = when (imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_NONE -> None
            EditorInfo.IME_ACTION_GO -> Go
            EditorInfo.IME_ACTION_SEARCH -> Search
            EditorInfo.IME_ACTION_SEND -> Send
            EditorInfo.IME_ACTION_NEXT -> Next
            EditorInfo.IME_ACTION_DONE -> Done
            EditorInfo.IME_ACTION_PREVIOUS -> Previous
            else -> Unspecified
        }
    }
}

data class EditorContext(
    val before: String,
    val after: String,
    val selected: String,
    val packageName: String?,
    val imeAction: ImeAction,
    val isEmpty: Boolean,
    val spacesWords: Boolean = true,
) {
    fun textFor(scope: RewriteScope): String = when (scope) {
        RewriteScope.Selection -> selected
        RewriteScope.All -> before + selected + after
        RewriteScope.Paragraph -> paragraphBounds().let { (start, end) -> (before + selected + after).substring(start, end) }
    }

    fun paragraphBounds(): Pair<Int, Int> {
        val text = before + selected + after
        val start = text.lastIndexOf('\n', before.length - 1).let { if (it < 0) 0 else it + 1 }
        val end = text.indexOf('\n', before.length + selected.length).let { if (it < 0) text.length else it }
        return start to end
    }

    companion object {
        const val MAX_SIDE = 1000

        val Empty = EditorContext("", "", "", null, ImeAction.Unspecified, isEmpty = true)

        fun of(
            before: CharSequence?,
            after: CharSequence?,
            selected: CharSequence?,
            packageName: String?,
            imeAction: ImeAction,
            spacesWords: Boolean = true,
        ): EditorContext {
            val b = before?.toString().orEmpty().takeLast(MAX_SIDE)
            val a = after?.toString().orEmpty().take(MAX_SIDE)
            val s = selected?.toString().orEmpty()
            return EditorContext(b, a, s, packageName, imeAction, isEmpty = b.isEmpty() && a.isEmpty() && s.isEmpty(), spacesWords = spacesWords)
        }
    }
}

interface TextTarget {
    fun context(): EditorContext

    fun insert(text: String): Boolean

    fun replace(scope: RewriteScope, text: String): Boolean

    fun undoLast(): Boolean

    fun redo(): Boolean
}
