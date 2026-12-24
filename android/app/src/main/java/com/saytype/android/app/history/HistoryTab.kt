package com.saytype.android.app.history

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saytype.android.R
import com.saytype.android.app.LocalServices
import com.saytype.android.app.LocalSettings
import com.saytype.android.app.ui.AppDialog
import com.saytype.android.app.ui.AppIcons
import com.saytype.android.app.ui.AppSheet
import com.saytype.android.app.ui.ChoiceRow
import com.saytype.android.app.ui.EmptyState
import com.saytype.android.app.ui.IconAction
import com.saytype.android.app.ui.RowDivider
import com.saytype.android.app.ui.SettingRow
import com.saytype.android.app.ui.SheetRows
import com.saytype.android.app.ui.TabHeader
import com.saytype.android.app.ui.Tag
import com.saytype.android.app.ui.Tone
import com.saytype.android.app.ui.color
import com.saytype.android.app.ui.dayText
import com.saytype.android.app.ui.durationText
import com.saytype.android.app.ui.timeText
import com.saytype.android.core.session.VoiceMode
import com.saytype.android.core.settings.Retention
import com.saytype.android.core.storage.HistoryEntry
import com.saytype.android.core.storage.HistoryStatus
import com.saytype.android.core.storage.RetentionSweep
import com.saytype.android.design.OtSection
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtTheme
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.launch

private class PendingRetention(val choice: Retention, val deletes: Int)

@Composable
fun HistoryTab() {
    val services = LocalServices.current
    val settings = LocalSettings.current
    val scope = rememberCoroutineScope()
    val actions = rememberHistoryActions()
    val entries by produceState<List<HistoryEntry>?>(null) { services.core.history.entries.collect { value = it } }
    val running by services.retrier.running.collectAsStateWithLifecycle()
    var openId by rememberSaveable { mutableStateOf<Long?>(null) }
    var choosingRetention by rememberSaveable { mutableStateOf(false) }
    var pending by remember { mutableStateOf<PendingRetention?>(null) }
    var deletingAll by rememberSaveable { mutableStateOf(false) }

    val all = entries ?: return
    val days = remember(all) { ZoneId.systemDefault().let { HistoryDay.group(all, LocalDate.now(it), it) } }

    fun keep(choice: Retention) {
        services.update { it.copy(retention = choice) }
        services.core.scope.launch { services.core.history.sweep(choice, System.currentTimeMillis()) }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "header") {
            TabHeader(stringResource(R.string.app_tab_history)) {
                if (all.isNotEmpty()) IconAction(AppIcons.Delete, stringResource(R.string.app_history_delete_all), { deletingAll = true })
            }
        }
        item(key = "retention") {
            OtSection(Modifier.padding(horizontal = OtSpacing.page)) {
                SettingRow(
                    stringResource(R.string.app_retention),
                    { choosingRetention = true },
                    subtitle = stringResource(R.string.app_retention_note),
                    value = stringResource(settings.retention.label()),
                )
            }
        }
        if (all.isEmpty()) {
            item(key = "empty") {
                if (settings.retention == Retention.Never) {
                    EmptyState(AppIcons.History, stringResource(R.string.app_history_off), stringResource(R.string.app_history_off_body))
                } else {
                    EmptyState(AppIcons.Bars, stringResource(R.string.app_history_empty), stringResource(R.string.app_history_empty_body))
                }
            }
        }
        days.forEach { day ->
            item(key = "day-${day.date}") {
                Text(
                    when (day.label) {
                        HistoryDay.Label.Today -> stringResource(R.string.app_today)
                        HistoryDay.Label.Yesterday -> stringResource(R.string.app_yesterday)
                        HistoryDay.Label.Date -> dayText(day.date)
                    },
                    style = OtTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold),
                    color = OtTheme.colors.textSecondary,
                    modifier = Modifier
                        .padding(horizontal = OtSpacing.page)
                        .padding(top = OtSpacing.xxl, bottom = OtSpacing.xs)
                        .semantics { heading() },
                )
            }
            itemsIndexed(day.entries, key = { _, entry -> entry.id }) { index, entry ->
                EntryRow(
                    entry,
                    first = index == 0,
                    retrying = entry.id in running,
                    onOpen = { openId = entry.id },
                    onCopy = { actions.copy(entry) },
                    onRetry = { actions.retry(entry) },
                )
            }
        }
        item(key = "end") { Column(Modifier.size(OtSpacing.xl)) {} }
    }

    all.firstOrNull { it.id == openId }?.let { entry ->
        EntrySheet(entry, retrying = entry.id in running, actions = actions, onDismiss = { openId = null })
    }
    if (choosingRetention) {
        AppSheet({ choosingRetention = false }, stringResource(R.string.app_retention)) {
            SheetRows {
                Retention.entries.forEach { choice ->
                    ChoiceRow(stringResource(choice.label()), choice == settings.retention, {
                        choosingRetention = false
                        val deletes = RetentionSweep.expired(all, choice, System.currentTimeMillis()).size
                        if (deletes > 0) pending = PendingRetention(choice, deletes) else keep(choice)
                    })
                }
            }
        }
    }
    pending?.let { change ->
        AppDialog(
            title = stringResource(if (change.choice == Retention.Never) R.string.app_retention_off_title else R.string.app_retention_confirm_title),
            body = pluralStringResource(R.plurals.app_retention_confirm_body, change.deletes, change.deletes),
            confirm = stringResource(R.string.app_delete),
            onConfirm = {
                keep(change.choice)
                pending = null
            },
            onDismiss = { pending = null },
            destructive = true,
        )
    }
    if (deletingAll) {
        AppDialog(
            title = stringResource(R.string.app_history_delete_all_title),
            body = pluralStringResource(R.plurals.app_retention_confirm_body, all.size, all.size),
            confirm = stringResource(R.string.app_delete),
            onConfirm = {
                deletingAll = false
                scope.launch { services.core.history.sweep(Retention.Never, System.currentTimeMillis()) }
            },
            onDismiss = { deletingAll = false },
            destructive = true,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EntryRow(
    entry: HistoryEntry,
    first: Boolean,
    retrying: Boolean,
    onOpen: () -> Unit,
    onCopy: () -> Unit,
    onRetry: () -> Unit,
) {
    val colors = OtTheme.colors
    val look = entry.look()
    Column {
        if (!first) RowDivider(Modifier.padding(horizontal = OtSpacing.page), start = 0.dp, end = 0.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onOpen)
                .heightIn(min = 72.dp)
                .padding(start = OtSpacing.page, end = OtSpacing.sm, top = OtSpacing.lg, bottom = OtSpacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(OtSpacing.md),
        ) {
            if (look != null) Icon(look.icon, null, Modifier.size(22.dp), tint = look.tone.color())
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(OtSpacing.xs + OtSpacing.xxs)) {
                Text(
                    if (look == null) entry.text else stringResource(look.label),
                    style = OtTheme.type.body,
                    color = colors.textPrimary,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(OtSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(OtSpacing.xs),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(timeText(entry.createdAt), style = OtTheme.type.footnote, color = colors.textTertiary)
                    if (entry.durationMs > 0) Text(durationText(entry.durationMs), style = OtTheme.type.footnote, color = colors.textTertiary)
                    rememberAppName(entry.appPackage)?.let { Text(it, style = OtTheme.type.footnote, color = colors.textTertiary) }
                    if (entry.mode != VoiceMode.Dictation) Tag(entry.mode.label(), icon = entry.mode.icon())
                }
            }
            when {
                retrying -> CircularProgressIndicator(Modifier.padding(14.dp).size(20.dp), color = colors.textSecondary, strokeWidth = 2.dp)
                look == null -> IconAction(AppIcons.Copy, stringResource(R.string.app_copy), onCopy, tint = colors.textSecondary)
                entry.canRetry -> IconAction(AppIcons.Retry, stringResource(R.string.app_retry), onRetry)
            }
        }
    }
}

class EntryLook(val icon: ImageVector, val tone: Tone, @param:StringRes val label: Int, @param:StringRes val body: Int)

fun HistoryEntry.look(): EntryLook? = when (status) {
    HistoryStatus.Ok -> null
    HistoryStatus.Silent -> EntryLook(AppIcons.MicOff, Tone.Neutral, R.string.app_entry_silent, R.string.app_entry_silent_body)
    HistoryStatus.Cancelled -> EntryLook(AppIcons.Close, Tone.Neutral, R.string.app_entry_cancelled, retryBody(R.string.app_entry_cancelled_body))
    HistoryStatus.Failed -> EntryLook(AppIcons.Warning, Tone.Error, R.string.app_entry_failed, retryBody(R.string.app_entry_failed_body))
}

@StringRes
private fun HistoryEntry.retryBody(@StringRes body: Int): Int = if (canRetry || audioPath == null) body else R.string.app_entry_edit_body

val HistoryEntry.text: String get() = refinedText.ifEmpty { rawText }

@StringRes
fun Retention.label(): Int = when (this) {
    Retention.Never -> R.string.app_retention_never
    Retention.Day -> R.string.app_retention_day
    Retention.Week -> R.string.app_retention_week
    Retention.Month -> R.string.app_retention_month
    Retention.Year -> R.string.app_retention_year
    Retention.Forever -> R.string.app_retention_forever
}
