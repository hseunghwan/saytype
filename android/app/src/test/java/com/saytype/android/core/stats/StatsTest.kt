package com.saytype.android.core.stats

import com.saytype.android.core.session.VoiceMode
import com.saytype.android.core.storage.HistoryEntry
import com.saytype.android.core.storage.HistoryStatus
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class StatsTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 24)

    private fun entry(date: LocalDate, words: Int = 10, ms: Long = 6_000, status: HistoryStatus = HistoryStatus.Ok) = HistoryEntry(
        createdAt = date.atTime(12, 0).toInstant(zone).toEpochMilli(),
        mode = VoiceMode.Dictation, rawText = "", refinedText = "", audioPath = null,
        status = status, durationMs = ms, wordCount = words, appPackage = null,
    )

    @Test
    fun wordsCountSpacedScriptsByTokenAndCjkByCharacter() {
        assertEquals(2, Stats.countWords("Hello, world!"))
        assertEquals(2, Stats.countWords("안녕하세요 반갑습니다"))
        assertEquals(4, Stats.countWords("你好世界"))
        assertEquals(4, Stats.countWords("I like 寿司"))
        assertEquals(0, Stats.countWords(" — ... "))
        assertEquals(1, Stats.countWords("v2.0"))
    }

    @Test
    fun summaryAddsUpOnlySuccessfulDictations() {
        val stats = Stats.summarize(
            listOf(
                entry(today, words = 100, ms = 60_000),
                entry(today, words = 50, ms = 30_000),
                entry(today, words = 999, ms = 1, status = HistoryStatus.Failed),
            ),
            today, zone,
        )
        assertEquals(150, stats.words)
        assertEquals(90_000L, stats.dictationMs)
        assertEquals(100, stats.wordsPerMinute)
        assertEquals(150 * 60_000L / 40 - 90_000L, stats.timeSavedMs)
    }

    @Test
    fun timeSavedNeverGoesNegativeAndEmptyHistoryIsZero() {
        assertEquals(0L, Stats.summarize(listOf(entry(today, words = 1, ms = 600_000)), today, zone).timeSavedMs)
        assertEquals(UsageStats(0, 0, 0, 0, 0, 0, 0), Stats.summarize(emptyList(), today, zone))
    }

    @Test
    fun streaksCountConsecutiveActiveDays() {
        val days = listOf(0, 1, 2, 5, 6, 7, 8).map { today.minusDays(it.toLong()) }
        val stats = Stats.summarize(days.map { entry(it) } + entry(today), today, zone)
        assertEquals(7, stats.activeDays)
        assertEquals(3, stats.currentStreak)
        assertEquals(4, stats.longestStreak)
    }

    @Test
    fun currentStreakSurvivesUntilTodayIsOver() {
        val stats = Stats.summarize(listOf(entry(today.minusDays(1)), entry(today.minusDays(2))), today, zone)
        assertEquals(2, stats.currentStreak)
        assertEquals(0, Stats.summarize(listOf(entry(today.minusDays(2))), today, zone).currentStreak)
    }

    @Test
    fun heatmapCoversWholeWeeksUpToTodayWithRelativeLevels() {
        val entries = List(8) { entry(today) } + List(2) { entry(today.minusDays(3)) } + entry(today.minusDays(1)) +
            entry(today.minusDays(60))
        val cells = Stats.heatmap(entries, today, zone, weeks = 2)
        assertEquals(LocalDate.of(2026, 12, 13), cells.first().date)
        assertEquals(today, cells.last().date)
        assertEquals(12, cells.size)
        val byDate = cells.associateBy { it.date }
        assertEquals(4, byDate.getValue(today).level)
        assertEquals(1, byDate.getValue(today.minusDays(3)).level)
        assertEquals(1, byDate.getValue(today.minusDays(1)).level)
        assertEquals(0, byDate.getValue(today.minusDays(2)).level)
    }
}
