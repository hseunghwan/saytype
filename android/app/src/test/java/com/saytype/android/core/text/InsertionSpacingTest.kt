package com.saytype.android.core.text

import org.junit.Assert.assertEquals
import org.junit.Test

class InsertionSpacingTest {
    private fun fit(before: String, text: String, after: String = "") =
        before + InsertionSpacing.fit(text, EditorContext.of(before, after, "", null, ImeAction.Unspecified)) + after

    @Test
    fun `a sentence after a sentence is separated`() {
        assertEquals("Tell the team. 내일 만나요.", fit("Tell the team.", "내일 만나요."))
        assertEquals("안녕하세요 반갑습니다", fit("안녕하세요", "반갑습니다"))
    }

    @Test
    fun `text in the middle of a line is separated on both sides`() {
        assertEquals("tomorrow at three and tell", fit("tomorrow ", "at three", "and tell"))
    }

    @Test
    fun `existing whitespace and empty fields add nothing`() {
        assertEquals("Hello", fit("", "Hello"))
        assertEquals("one two", fit("one ", "two"))
        assertEquals("one\ntwo three", fit("one\n", "two", " three"))
    }

    @Test
    fun `punctuation stays attached`() {
        assertEquals("see (this)", fit("see (", "this", ")"))
        assertEquals("he said \"yes\"", fit("he said \"", "yes", "\""))
        assertEquals("\"yes\" he said", fit("\"yes\"", "he said"))
        assertEquals("done, thanks", fit("", "done", ", thanks"))
        assertEquals("@minji", fit("@", "minji"))
    }

    @Test
    fun `scripts written without spaces are joined`() {
        assertEquals("今天开会。明天休息。", fit("今天开会。", "明天休息。"))
        assertEquals("会議は明日です", fit("会議は", "明日です"))
    }

    @Test
    fun `address fields get the text as spoken`() {
        val url = EditorContext.of("example.com", "", "", null, ImeAction.Go, spacesWords = false)
        assertEquals("slash docs", InsertionSpacing.fit("slash docs", url))
    }
}
