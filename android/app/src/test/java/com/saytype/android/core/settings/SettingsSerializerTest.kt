package com.saytype.android.core.settings

import androidx.datastore.core.CorruptionException
import com.saytype.android.core.language.LanguageCode
import com.saytype.android.core.language.LanguageVariant
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream

class SettingsSerializerTest {
    private fun read(text: String) = runBlocking { SettingsSerializer.readFrom(text.byteInputStream()) }

    @Test
    fun roundTripsEveryField() = runBlocking {
        val settings = Settings(
            server = ServerSettings("http://10.0.2.2:8787/v1", "tok", "large-v3", "sonnet"),
            recognitionLanguage = LanguageCode("ko"),
            translationTargets = listOf(LanguageCode("en"), LanguageCode("ja")),
            languageVariants = setOf(LanguageVariant.EnGb),
            appearance = Appearance.Dark,
            retention = Retention.Week,
            onboarding = OnboardingFlags(privacyAccepted = true, practiceDone = setOf(PracticeStep.Translate), setupPassed = setOf(SetupStep.Server)),
        )
        val out = ByteArrayOutputStream()
        SettingsSerializer.writeTo(settings, out)
        assertEquals(settings, read(out.toString(Charsets.UTF_8)))
    }

    @Test
    fun missingAndUnknownFieldsFallBackToDefaults() {
        assertEquals(Settings(haptics = false), read("""{"haptics":false,"addedLater":1}"""))
        assertEquals(Settings.DEFAULT_LIMIT_SECONDS, read("{}").recordingLimitSeconds)
        assertEquals("", read("{}").server.baseUrl)
    }

    @Test
    fun storedValuesAreNormalized() {
        val settings = read("""{"translationTargets":["en","ja","ko","fr","en"],"recordingLimitSeconds":5,"bubbleDockY":3}""")
        assertEquals(listOf("en", "ja", "ko"), settings.translationTargets.map { it.value })
        assertEquals(Settings.MIN_LIMIT_SECONDS, settings.recordingLimitSeconds)
        assertEquals(1f, settings.bubbleDockY)
    }

    @Test
    fun unreadableFileIsReportedAsCorruption() {
        for (text in listOf("not json", """{"recognitionLanguage":"Korean!"}""")) {
            try {
                read(text)
                fail("expected corruption for $text")
            } catch (_: CorruptionException) {
            }
        }
    }

    @Test
    fun choosingAVariantReplacesTheOneForTheSameLanguage() {
        val settings = Settings().withVariant(LanguageVariant.EnUs).withVariant(LanguageVariant.PtBr).withVariant(LanguageVariant.EnGb)
        assertEquals(setOf(LanguageVariant.EnGb, LanguageVariant.PtBr), settings.languageVariants)
    }

    @Test
    fun sessionConfigFollowsSettings() {
        assertEquals(120_000L, Settings(recordingLimitSeconds = 120, polishEnabled = false).sessionConfig.recordingLimitMs)
        assertEquals(false, Settings(polishEnabled = false).sessionConfig.polishEnabled)
    }

    @Test
    fun grantingBubblePermissionsTurnsItOnOnceAndThenRespectsTheSwitch() {
        val on = Settings().withBubbleTurnedOnOnce()
        assertEquals(true, on.bubbleEnabled)
        val switchedOff = on.copy(bubbleEnabled = false)
        assertEquals(false, switchedOff.withBubbleTurnedOnOnce().bubbleEnabled)
    }
}
