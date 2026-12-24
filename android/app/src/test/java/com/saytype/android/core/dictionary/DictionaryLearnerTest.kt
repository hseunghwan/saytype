package com.saytype.android.core.dictionary

import com.saytype.android.core.gateway.ChatMessage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class DictionaryLearnerTest {
    @Test
    fun findsAWordTheUserReplaced() {
        assertEquals(
            listOf(Correction("cloud", "Claude")),
            EditDiff.corrections("ask cloud to review the pull request", "ask Claude to review the pull request"),
        )
    }

    @Test
    fun findsReplacementsInsideLongerFieldText() {
        val field = "Earlier notes. meeting with Jon Smyth about OpenAI pricing. Later text."
        assertEquals(
            listOf(Correction("john smith", "Jon Smyth"), Correction("open ai", "OpenAI")),
            EditDiff.corrections("meeting with john smith about open ai pricing", field),
        )
    }

    @Test
    fun handlesEditsAtTheStartAndEndOfTheInsertedText() {
        assertEquals(
            listOf(Correction("kotlin", "Kotlin"), Correction("jetpak", "Jetpack")),
            EditDiff.corrections("kotlin is great with jetpak", "Kotlin is great with Jetpack"),
        )
    }

    @Test
    fun ignoresUnchangedTextPureInsertionsAndDeletions() {
        assertEquals(emptyList<Correction>(), EditDiff.corrections("send it today", "send it today"))
        assertEquals(emptyList<Correction>(), EditDiff.corrections("send it today", "please send it today now"))
        assertEquals(emptyList<Correction>(), EditDiff.corrections("send it right now today", "send it today"))
    }

    @Test
    fun ignoresRewritesAndLongReplacements() {
        assertEquals(emptyList<Correction>(), EditDiff.corrections("send the report today", "the quarterly numbers are attached below"))
        assertEquals(
            emptyList<Correction>(),
            EditDiff.corrections("we meet at noon on friday", "we meet at a completely different time and place on friday"),
        )
        assertEquals(emptyList<Correction>(), EditDiff.corrections("call me at five", "call me at 5"))
    }

    @Test
    fun confirmationKeepsOnlyCandidateReplacements() {
        val candidates = listOf(Correction("cloud", "Claude"), Correction("there", "their"))
        assertEquals(listOf("Claude"), DictionaryLearner.parseConfirmed("- \"Claude\"\nOpenAI\n\nClaude", candidates))
        assertEquals(emptyList<String>(), DictionaryLearner.parseConfirmed("NONE", candidates))
    }

    @Test
    fun learnAsksOnceAndSkipsKnownTerms() = runBlocking {
        val asked = mutableListOf<List<ChatMessage>>()
        val learner = DictionaryLearner { asked += it; "Jetpack\nKotlin" }
        val learned = learner.learn("kotlin is great with jetpak", "Kotlin is great with Jetpack", known = listOf("kotlin"))
        assertEquals(listOf("Jetpack"), learned)
        assertEquals(1, asked.size)
        assertEquals("\"jetpak\" -> \"Jetpack\"", asked.single()[1].content)
    }

    @Test
    fun learnMakesNoCallWithoutCandidates() = runBlocking {
        val learner = DictionaryLearner { error("must not be called") }
        assertEquals(emptyList<String>(), learner.learn("same text", "same text", emptyList()))
    }
}
