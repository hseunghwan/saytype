package com.saytype.android.app.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.saytype.android.R
import com.saytype.android.app.LocalServices
import com.saytype.android.app.ui.dayText
import com.saytype.android.app.ui.durationText
import com.saytype.android.core.stats.HeatCell
import com.saytype.android.core.stats.Stats
import com.saytype.android.core.stats.UsageStats
import com.saytype.android.design.OtColors
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtTheme
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

private const val HEAT_WEEKS = 26
private val HEAT_GAP = 3.dp
private val HEAT_CELL = 13.dp

private class Usage(val stats: UsageStats, val cells: List<HeatCell>)

@Composable
fun StatsCard() {
    val history = LocalServices.current.core.history
    val usage by produceState<Usage?>(null) {
        history.entries.map { entries ->
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            Usage(Stats.summarize(entries, today, zone), Stats.heatmap(entries, today, zone, HEAT_WEEKS))
        }.flowOn(Dispatchers.Default).collect { value = it }
    }
    val shown = usage ?: return
    val stats = shown.stats
    val colors = OtTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = OtSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(OtSpacing.lg),
    ) {
        Column(Modifier.semantics(mergeDescendants = true) { heading() }) {
            Text(number(stats.words), style = OtTheme.type.display, color = colors.textPrimary)
            Text(pluralStringResource(R.plurals.app_stats_words, stats.words), style = OtTheme.type.body, color = colors.textSecondary)
        }
        if (stats.words == 0) {
            Text(stringResource(R.string.app_stats_empty), style = OtTheme.type.body, color = colors.textSecondary)
        } else {
            Metrics(stats)
        }
        Heatmap(shown.cells, stats)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Metrics(stats: UsageStats) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(OtSpacing.md),
        verticalArrangement = Arrangement.spacedBy(OtSpacing.md),
        maxItemsInEachRow = 3,
    ) {
        val cell = Modifier.weight(1f).widthIn(min = 96.dp)
        Metric(durationText(stats.timeSavedMs), stringResource(R.string.app_stats_saved), cell)
        Metric(stringResource(R.string.app_stats_wpm, number(stats.wordsPerMinute)), stringResource(R.string.app_stats_speed), cell)
        Metric(durationText(stats.dictationMs), stringResource(R.string.app_stats_spoken), cell)
    }
}

@Composable
private fun Metric(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(value, style = OtTheme.type.headline, color = OtTheme.colors.textPrimary)
        Text(label, style = OtTheme.type.footnote, color = OtTheme.colors.textSecondary)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Heatmap(cells: List<HeatCell>, stats: UsageStats) {
    val colors = OtTheme.colors
    val locale = LocalConfiguration.current.locales[0]
    val measurer = rememberTextMeasurer()
    val labelStyle = OtTheme.type.caption.copy(color = colors.textTertiary)
    var picked by remember { mutableStateOf<HeatCell?>(null) }
    val summary = stringResource(R.string.app_heat_summary, stats.activeDays, stats.currentStreak, stats.longestStreak)
    Column(verticalArrangement = Arrangement.spacedBy(OtSpacing.sm)) {
        BoxWithConstraints(Modifier.fillMaxWidth().semantics { contentDescription = summary }) {
            val weeks = ((maxWidth + HEAT_GAP) / (HEAT_CELL + HEAT_GAP)).toInt().coerceIn(1, HEAT_WEEKS)
            val visible = cells.drop((HEAT_WEEKS - weeks) * 7)
            val step = (maxWidth + HEAT_GAP) / weeks
            val months = with(LocalDensity.current) { labelStyle.lineHeight.toDp() } + OtSpacing.xxs
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(months + step * 7)
                    .pointerInput(visible, months) {
                        detectTapGestures { at ->
                            val index = (at.x / step.toPx()).toInt() * 7 + ((at.y - months.toPx()) / step.toPx()).toInt()
                            picked = visible.getOrNull(index)?.takeIf { it != picked && at.y > months.toPx() }
                        }
                    },
            ) {
                val side = (step - HEAT_GAP).toPx()
                var labelEnd = 0f
                visible.forEachIndexed { index, cell ->
                    val left = index / 7 * step.toPx()
                    val top = months.toPx() + index % 7 * step.toPx()
                    if (cell.date.dayOfMonth == 1 || index == 0) {
                        val text = measurer.measure(cell.date.month.getDisplayName(TextStyle.SHORT, locale), labelStyle)
                        if (left >= labelEnd && left + text.size.width <= size.width) {
                            drawText(text, topLeft = Offset(left, 0f))
                            labelEnd = left + text.size.width + HEAT_CELL.toPx()
                        }
                    }
                    val corner = CornerRadius(3.dp.toPx())
                    drawRoundRect(heatColor(colors, cell.level), Offset(left, top), Size(side, side), corner)
                    if (cell == picked) drawRoundRect(colors.textPrimary, Offset(left, top), Size(side, side), corner, Stroke(1.5.dp.toPx()))
                }
            }
        }
        val note = picked?.let {
            stringResource(R.string.app_heat_day, dayText(it.date), pluralStringResource(R.plurals.app_heat_takes, it.count, it.count))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(OtSpacing.xs)) {
            Text(note.orEmpty(), style = OtTheme.type.footnote, color = colors.textSecondary, modifier = Modifier.weight(1f))
            Row(
                Modifier.clearAndSetSemantics {},
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HEAT_GAP),
            ) {
                Text(stringResource(R.string.app_heat_less), style = OtTheme.type.caption, color = colors.textTertiary)
                repeat(Stats.HEAT_LEVELS + 1) { level ->
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(heatColor(colors, level)))
                }
                Text(stringResource(R.string.app_heat_more), style = OtTheme.type.caption, color = colors.textTertiary)
            }
        }
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(OtSpacing.md),
            verticalArrangement = Arrangement.spacedBy(OtSpacing.md),
            maxItemsInEachRow = 3,
        ) {
            val cell = Modifier.weight(1f).widthIn(min = 96.dp)
            Metric(days(stats.activeDays), stringResource(R.string.app_heat_active), cell)
            Metric(days(stats.currentStreak), stringResource(R.string.app_heat_current), cell)
            Metric(days(stats.longestStreak), stringResource(R.string.app_heat_longest), cell)
        }
    }
}

@Composable
private fun days(count: Int) = pluralStringResource(R.plurals.app_days, count, count)

@Composable
private fun number(value: Int): String = NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(value)

private fun heatColor(colors: OtColors, level: Int): Color =
    if (level == 0) colors.fillTough else colors.textPrimary.copy(alpha = 0.2f + 0.7f * level / Stats.HEAT_LEVELS)
