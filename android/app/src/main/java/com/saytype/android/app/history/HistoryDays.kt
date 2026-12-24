package com.saytype.android.app.history

import com.saytype.android.core.storage.HistoryEntry
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class HistoryDay(val date: LocalDate, val label: Label, val entries: List<HistoryEntry>) {
    enum class Label { Today, Yesterday, Date }

    companion object {
        fun group(entries: List<HistoryEntry>, today: LocalDate, zone: ZoneId): List<HistoryDay> = entries
            .sortedByDescending { it.createdAt }
            .groupBy { Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDate() }
            .map { (date, dayEntries) ->
                val label = when (date) {
                    today -> Label.Today
                    today.minusDays(1) -> Label.Yesterday
                    else -> Label.Date
                }
                HistoryDay(date, label, dayEntries)
            }
    }
}
