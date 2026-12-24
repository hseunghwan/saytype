package com.saytype.android.app.ui

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.saytype.android.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun durationText(ms: Long): String {
    val seconds = ms / 1000
    val minutes = seconds / 60
    val hours = minutes / 60
    return when {
        minutes == 0L -> stringResource(R.string.app_duration_seconds, seconds)
        hours == 0L -> stringResource(R.string.app_duration_minutes, minutes)
        minutes % 60 == 0L -> stringResource(R.string.app_duration_hours, hours)
        else -> stringResource(R.string.app_duration_hours_minutes, hours, minutes % 60)
    }
}

fun clockText(ms: Long): String = "%d:%02d".format(ms / 60_000, ms / 1000 % 60)

@Composable
fun dayText(date: LocalDate): String {
    val locale = LocalConfiguration.current.locales[0]
    val sameYear = date.year == LocalDate.now().year
    val pattern = remember(locale, sameYear) { DateFormat.getBestDateTimePattern(locale, if (sameYear) "MMMdEEE" else "yMMMd") }
    return DateTimeFormatter.ofPattern(pattern, locale).format(date)
}

@Composable
fun timeText(epochMs: Long): String {
    val context = LocalContext.current
    return remember(context, epochMs) { DateFormat.getTimeFormat(context).format(epochMs) }
}

fun dayOf(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
