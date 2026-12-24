package com.saytype.android.core.stats

import com.saytype.android.core.storage.HistoryEntry
import com.saytype.android.core.storage.HistoryStatus
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.ceil
import kotlin.math.roundToInt

data class UsageStats(
    val words: Int,
    val dictationMs: Long,
    val timeSavedMs: Long,
    val wordsPerMinute: Int,
    val activeDays: Int,
    val currentStreak: Int,
    val longestStreak: Int,
)

data class HeatCell(val date: LocalDate, val count: Int, val level: Int)

object Stats {
    const val TYPING_WPM = 40
    const val HEAT_LEVELS = 4

    private val WORD = Regex("[\\p{L}\\p{N}]")

    fun countWords(text: String): Int = text.split(Regex("\\s+")).sumOf { token ->
        val cjk = token.count(::isCjk)
        val rest = token.filterNot(::isCjk)
        cjk + if (WORD.containsMatchIn(rest)) 1 else 0
    }

    fun summarize(entries: List<HistoryEntry>, today: LocalDate, zone: ZoneId): UsageStats {
        val done = entries.filter { it.status == HistoryStatus.Ok }
        val words = done.sumOf { it.wordCount }
        val ms = done.sumOf { it.durationMs }
        val typingMs = words * 60_000L / TYPING_WPM
        val days = done.map { day(it, zone) }.toSortedSet()
        return UsageStats(
            words = words,
            dictationMs = ms,
            timeSavedMs = (typingMs - ms).coerceAtLeast(0),
            wordsPerMinute = if (ms == 0L) 0 else (words * 60_000.0 / ms).roundToInt(),
            activeDays = days.size,
            currentStreak = currentStreak(days, today),
            longestStreak = longestStreak(days),
        )
    }

    fun heatmap(
        entries: List<HistoryEntry>,
        today: LocalDate,
        zone: ZoneId,
        weeks: Int,
        firstDayOfWeek: DayOfWeek = DayOfWeek.SUNDAY,
    ): List<HeatCell> {
        val counts = entries.filter { it.status == HistoryStatus.Ok }.groupingBy { day(it, zone) }.eachCount()
        val start = today.with(TemporalAdjusters.previousOrSame(firstDayOfWeek)).minusWeeks((weeks - 1).toLong())
        val max = counts.filterKeys { !it.isBefore(start) && !it.isAfter(today) }.values.maxOrNull() ?: 0
        return generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(today) }.map { date ->
            val count = counts[date] ?: 0
            HeatCell(date, count, if (count == 0) 0 else ceil(HEAT_LEVELS * count.toDouble() / max).toInt())
        }.toList()
    }

    private fun day(entry: HistoryEntry, zone: ZoneId) = Instant.ofEpochMilli(entry.createdAt).atZone(zone).toLocalDate()

    private fun currentStreak(days: Set<LocalDate>, today: LocalDate): Int {
        var day = if (today in days) today else today.minusDays(1)
        var streak = 0
        while (day in days) {
            streak++
            day = day.minusDays(1)
        }
        return streak
    }

    private fun longestStreak(days: Collection<LocalDate>): Int {
        var longest = 0
        var run = 0
        var previous: LocalDate? = null
        for (day in days) {
            run = if (previous != null && ChronoUnit.DAYS.between(previous, day) == 1L) run + 1 else 1
            longest = maxOf(longest, run)
            previous = day
        }
        return longest
    }

    private fun isCjk(c: Char): Boolean = when (Character.UnicodeScript.of(c.code)) {
        Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA -> true
        else -> false
    }
}
