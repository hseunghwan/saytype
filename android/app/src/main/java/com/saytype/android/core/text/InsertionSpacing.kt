package com.saytype.android.core.text

import java.lang.Character.UnicodeScript

object InsertionSpacing {
    private const val CLOSING = ".,!?;:)]}\"'”’…%"
    private const val OPENING = "([{“‘"
    private val unspacedScripts = setOf(
        UnicodeScript.HAN, UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA,
        UnicodeScript.THAI, UnicodeScript.LAO, UnicodeScript.KHMER, UnicodeScript.MYANMAR,
    )

    fun fit(text: String, context: EditorContext): String {
        if (text.isEmpty() || !context.spacesWords) return text
        val lead = if (needsSpace(context.before, text)) " " else ""
        val trail = if (needsSpace(text, context.after)) " " else ""
        return lead + text + trail
    }

    private fun needsSpace(left: String, right: String): Boolean {
        if (left.isEmpty() || right.isEmpty()) return false
        val last = left.codePointBefore(left.length)
        val first = right.codePointAt(0)
        return !unspaced(last) && !unspaced(first) &&
            (Character.isLetterOrDigit(last) || (last.isIn(CLOSING) && !opensQuote(left))) &&
            (Character.isLetterOrDigit(first) || first.isIn(OPENING))
    }

    private fun opensQuote(left: String): Boolean =
        left.last() in "\"'" && (left.length == 1 || left[left.length - 2].isWhitespace() || left[left.length - 2] in "([{")

    private fun unspaced(codePoint: Int) = UnicodeScript.of(codePoint) in unspacedScripts

    private fun Int.isIn(chars: String) = chars.indexOf(this.toChar()) >= 0 && Character.isBmpCodePoint(this)
}
