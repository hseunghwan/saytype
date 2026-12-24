package com.saytype.android.app.dictionary

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.saytype.android.R
import com.saytype.android.app.LocalServices
import com.saytype.android.app.setup.CheckBoxMark
import com.saytype.android.app.ui.AppDialog
import com.saytype.android.app.ui.AppIcons
import com.saytype.android.app.ui.EmptyState
import com.saytype.android.app.ui.IconAction
import com.saytype.android.app.ui.LabeledField
import com.saytype.android.app.ui.LocalToasts
import com.saytype.android.app.ui.RowDivider
import com.saytype.android.app.ui.SearchField
import com.saytype.android.app.ui.TabHeader
import com.saytype.android.app.ui.Tag
import com.saytype.android.app.ui.TextAction
import com.saytype.android.core.storage.DictionaryTerm
import com.saytype.android.core.storage.TermSource
import com.saytype.android.design.OtPillButton
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtTheme
import kotlinx.coroutines.launch

private sealed interface Editing {
    data object New : Editing

    data class Existing(val term: DictionaryTerm) : Editing
}

@Composable
fun DictionaryTab() {
    val services = LocalServices.current
    val toasts = LocalToasts.current
    val context = LocalContext.current
    val terms by produceState<List<DictionaryTerm>?>(null) { services.core.dictionary.terms.collect { value = it } }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(DictionaryFilter.All) }
    var picked by remember { mutableStateOf<Set<Long>?>(null) }
    var editing by remember { mutableStateOf<Editing?>(null) }
    var deleting by remember { mutableStateOf(emptyList<DictionaryTerm>()) }

    val all = terms ?: return
    val shown = remember(all, filter, query) { filter.apply(all, query) }
    val selecting = picked
    BackHandler(enabled = selecting != null) { picked = null }

    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "header") {
            if (selecting == null) {
                TabHeader(stringResource(R.string.app_tab_dictionary)) {
                    if (all.isNotEmpty()) IconAction(AppIcons.Select, stringResource(R.string.app_dictionary_select), { picked = emptySet() })
                    IconAction(AppIcons.Add, stringResource(R.string.app_dictionary_add), { editing = Editing.New })
                }
            } else {
                SelectionHeader(
                    count = selecting.size,
                    onClose = { picked = null },
                    onAll = { picked = if (selecting.size == shown.size) emptySet() else shown.map { it.id }.toSet() },
                    onDelete = { deleting = all.filter { it.id in selecting } },
                )
            }
        }
        if (all.isNotEmpty()) {
            item(key = "search") {
                SearchField(query, { query = it }, stringResource(R.string.app_dictionary_search), Modifier.padding(horizontal = OtSpacing.page))
            }
            item(key = "filters") { Filters(filter, all) { filter = it } }
        }
        when {
            all.isEmpty() -> item(key = "empty") {
                EmptyState(AppIcons.Dictionary, stringResource(R.string.app_dictionary_empty), stringResource(R.string.app_dictionary_empty_body)) {
                    OtPillButton(stringResource(R.string.app_dictionary_add), { editing = Editing.New }, Modifier.padding(top = OtSpacing.md))
                }
            }
            shown.isEmpty() -> item(key = "none") {
                if (query.isBlank()) {
                    EmptyState(AppIcons.Dictionary, stringResource(filter.emptyTitle()), stringResource(filter.emptyBody()))
                } else {
                    EmptyState(
                        AppIcons.Search,
                        stringResource(R.string.app_dictionary_no_match, query.trim()),
                        stringResource(R.string.app_dictionary_no_match_body),
                    )
                }
            }
        }
        itemsIndexed(shown, key = { _, term -> term.id }) { index, term ->
            TermRow(
                term,
                first = index == 0,
                picked = selecting?.contains(term.id),
                onClick = {
                    if (selecting == null) {
                        editing = Editing.Existing(term)
                    } else {
                        picked = if (term.id in selecting) selecting - term.id else selecting + term.id
                    }
                },
                onLongClick = { picked = selecting.orEmpty() + term.id },
            )
        }
        item(key = "end") { Box(Modifier.size(OtSpacing.xl)) }
    }

    editing?.let { target ->
        TermDialog(
            target = (target as? Editing.Existing)?.term,
            terms = all,
            onSave = { text ->
                editing = null
                services.core.scope.launch {
                    when (target) {
                        Editing.New -> services.core.dictionary.add(text, TermSource.Manual, System.currentTimeMillis())
                        is Editing.Existing -> services.core.dictionary.update(target.term.copy(term = text))
                    }
                    toasts.show(context.getString(R.string.app_dictionary_saved, text))
                }
            },
            onDelete = {
                editing = null
                deleting = listOfNotNull((target as? Editing.Existing)?.term)
            },
            onDismiss = { editing = null },
        )
    }
    if (deleting.isNotEmpty()) {
        AppDialog(
            title = if (deleting.size == 1) {
                stringResource(R.string.app_dictionary_delete_one, deleting.single().term)
            } else {
                pluralStringResource(R.plurals.app_dictionary_delete_many, deleting.size, deleting.size)
            },
            body = stringResource(R.string.app_dictionary_delete_body),
            confirm = stringResource(R.string.app_delete),
            onConfirm = {
                val ids = deleting.map { it.id }
                services.core.scope.launch { services.core.dictionary.delete(ids) }
                deleting = emptyList()
                picked = null
            },
            onDismiss = { deleting = emptyList() },
            destructive = true,
        )
    }
}

@Composable
private fun SelectionHeader(count: Int, onClose: () -> Unit, onAll: () -> Unit, onDelete: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = OtSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(AppIcons.Close, stringResource(R.string.app_cancel), onClose)
        Text(
            pluralStringResource(R.plurals.app_dictionary_selected, count, count),
            style = OtTheme.type.headline,
            color = OtTheme.colors.textPrimary,
            modifier = Modifier.weight(1f).padding(start = OtSpacing.xs),
        )
        TextAction(stringResource(R.string.app_dictionary_select_all), onAll)
        IconAction(AppIcons.Delete, stringResource(R.string.app_delete), onDelete, tint = OtTheme.colors.error, enabled = count > 0)
    }
}

@Composable
private fun Filters(current: DictionaryFilter, terms: List<DictionaryTerm>, onChoose: (DictionaryFilter) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = OtSpacing.page, vertical = OtSpacing.sm)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(OtSpacing.sm),
    ) {
        DictionaryFilter.entries.forEach { filter ->
            val selected = filter == current
            Row(
                Modifier
                    .heightIn(min = 48.dp)
                    .padding(vertical = OtSpacing.xs)
                    .clip(CircleShape)
                    .background(if (selected) OtTheme.colors.accentSoft else OtTheme.colors.fillThin)
                    .selectable(selected, role = Role.Tab, onClick = { onChoose(filter) })
                    .padding(horizontal = OtSpacing.lg),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(OtSpacing.xs + OtSpacing.xxs),
            ) {
                val color = if (selected) OtTheme.colors.accentText else OtTheme.colors.textSecondary
                Text(stringResource(filter.label()), style = OtTheme.type.bodyStrong, color = color)
                Text("${filter.apply(terms, "").size}", style = OtTheme.type.footnote, color = color)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TermRow(
    term: DictionaryTerm,
    first: Boolean,
    picked: Boolean?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Column {
        if (!first) RowDivider(Modifier.padding(horizontal = OtSpacing.page), start = 0.dp, end = 0.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .background(if (picked == true) OtTheme.colors.accentSoft else Color.Transparent)
                .combinedClickable(role = Role.Button, onLongClick = onLongClick, onClick = onClick)
                .semantics { if (picked != null) selected = picked }
                .heightIn(min = 64.dp)
                .padding(horizontal = OtSpacing.page, vertical = OtSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(OtSpacing.md),
        ) {
            if (picked != null) CheckBoxMark(picked)
            Text(term.term, style = OtTheme.type.bodyLarge, color = OtTheme.colors.textPrimary, modifier = Modifier.weight(1f))
            if (term.source == TermSource.Auto) Tag(stringResource(R.string.app_dictionary_learned), icon = AppIcons.Polish)
        }
    }
}

@Composable
private fun TermDialog(
    target: DictionaryTerm?,
    terms: List<DictionaryTerm>,
    onSave: (String) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(target?.term.orEmpty()) }
    val problem = TermProblem.of(text, target, terms)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AppDialog(
        title = stringResource(if (target == null) R.string.app_dictionary_add else R.string.app_dictionary_edit),
        confirm = stringResource(R.string.app_save),
        onConfirm = { onSave(text.trim()) },
        onDismiss = onDismiss,
        confirmEnabled = problem == null,
        extra = target?.let { { TextAction(stringResource(R.string.app_delete), onDelete, color = OtTheme.colors.error) } },
    ) {
        LabeledField(
            label = stringResource(R.string.app_dictionary_word),
            value = text,
            onValueChange = { text = it },
            fieldModifier = Modifier.focusRequester(focus),
            helper = stringResource(R.string.app_dictionary_word_help),
            error = when (problem) {
                TermProblem.TooLong -> stringResource(R.string.app_dictionary_too_long, TermProblem.MAX_LENGTH)
                TermProblem.Duplicate -> stringResource(R.string.app_dictionary_duplicate)
                TermProblem.Empty, null -> null
            },
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (problem == null) onSave(text.trim()) }),
        )
    }
}

@StringRes
private fun DictionaryFilter.label(): Int = when (this) {
    DictionaryFilter.All -> R.string.app_dictionary_all
    DictionaryFilter.Auto -> R.string.app_dictionary_auto
    DictionaryFilter.Manual -> R.string.app_dictionary_manual
}

@StringRes
private fun DictionaryFilter.emptyTitle(): Int =
    if (this == DictionaryFilter.Auto) R.string.app_dictionary_auto_empty else R.string.app_dictionary_manual_empty

@StringRes
private fun DictionaryFilter.emptyBody(): Int =
    if (this == DictionaryFilter.Auto) R.string.app_dictionary_auto_empty_body else R.string.app_dictionary_manual_empty_body
