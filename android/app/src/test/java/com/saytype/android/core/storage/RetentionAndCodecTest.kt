package com.saytype.android.core.storage

import com.saytype.android.core.language.LanguageCode
import com.saytype.android.core.session.RewriteScope
import com.saytype.android.core.session.VoiceMode
import com.saytype.android.core.settings.Retention
import org.junit.Assert.assertEquals
import org.junit.Test

class RetentionAndCodecTest {
    private val now = 10_000_000_000L
    private val day = 86_400_000L

    private fun entry(ageMs: Long) = HistoryEntry(
        createdAt = now - ageMs, mode = VoiceMode.Dictation, rawText = "", refinedText = "", audioPath = null,
        status = HistoryStatus.Ok, durationMs = 0, wordCount = 0, appPackage = null,
    )

    private val entries = listOf(entry(0), entry(day - 1), entry(day + 1), entry(8 * day), entry(400 * day))

    private fun expiredAges(retention: Retention) =
        RetentionSweep.expired(entries, retention, now).map { now - it.createdAt }

    @Test
    fun sweepRemovesEntriesOlderThanTheWindow() {
        assertEquals(listOf(day + 1, 8 * day, 400 * day), expiredAges(Retention.Day))
        assertEquals(listOf(8 * day, 400 * day), expiredAges(Retention.Week))
        assertEquals(listOf(400 * day), expiredAges(Retention.Year))
    }

    @Test
    fun foreverKeepsEverythingAndNeverKeepsNothing() {
        assertEquals(emptyList<Long>(), expiredAges(Retention.Forever))
        assertEquals(entries.size, expiredAges(Retention.Never).size)
    }

    @Test
    fun voiceModesRoundTripThroughTheirStoredForm() {
        val modes = listOf(
            VoiceMode.Dictation,
            VoiceMode.HelpMeWrite,
            VoiceMode.Translation(LanguageCode("zh-TW")),
            VoiceMode.Rewrite(RewriteScope.Paragraph),
        )
        for (mode in modes) assertEquals(mode, VoiceModeCodec.decode(VoiceModeCodec.encode(mode)))
        assertEquals(VoiceMode.Dictation, VoiceModeCodec.decode("something-new"))
    }
}
