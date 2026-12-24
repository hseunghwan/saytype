package com.saytype.android.keyboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.saytype.android.AppLink
import com.saytype.android.R
import com.saytype.android.core.session.RewriteScope
import com.saytype.android.core.session.SessionConfig
import com.saytype.android.core.session.SessionState
import com.saytype.android.core.session.VoiceMode
import com.saytype.android.design.OtMotion
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtTheme
import com.saytype.android.design.OtToastHost
import com.saytype.android.design.OtToastState
import kotlinx.coroutines.flow.Flow

@Composable
fun KeyboardScreen(
    model: KeyboardModel,
    levels: Flow<FloatArray>,
    toasts: OtToastState,
    landscape: Boolean,
    actions: KeyboardActions,
) {
    var hold by remember { mutableStateOf<Hold?>(null) }
    var width by remember { mutableFloatStateOf(0f) }
    val current by rememberUpdatedState(model)

    fun listener(anchor: Anchor, choices: () -> List<Choice>) = object : HoldListener {
        override fun onHold(topInRoot: Float): HoldAnswer {
            if (!current.canStart || anchor == Anchor.Edit && current.content == FieldContent.Empty) return HoldAnswer.TreatAsTap
            actions.haptic()
            hold = Hold(anchor, topInRoot, choices())
            return HoldAnswer.Accept
        }

        override fun onMove(position: Offset) {
            val before = hold ?: return
            val after = before.moveTo(position.x, position.y, width)
            if (after.active != before.active) actions.haptic()
            hold = after
        }

        override fun onRelease() {
            val picked = hold?.active
            hold = null
            if (picked != null) actions.pick(picked)
        }

        override fun onAbort() {
            hold = null
        }
    }

    val micHold = remember { listener(Anchor.Mic) { Choice.forMic(current.targets) } }
    val editHold = remember { listener(Anchor.Edit) { Choice.ForEdit } }

    val covered = toasts.current != null || model.showsHeld
    val headerAlpha by animateFloatAsState(if (covered) 0f else 1f, tween(OtMotion.STANDARD_MS))
    val header = Modifier.graphicsLayer { alpha = headerAlpha }

    Box(Modifier.fillMaxSize().onSizeChanged { width = it.width.toFloat() }) {
        val capsule: @Composable (Modifier) -> Unit = { modifier ->
            VoiceCapsule(model, levels, hold?.takeIf { it.anchor == Anchor.Mic }, micHold, actions, modifier)
        }
        val edit: @Composable () -> Unit = {
            EditButton(model, hold?.takeIf { it.anchor == Anchor.Edit }, editHold, actions)
        }
        if (landscape) {
            Row(Modifier.fillMaxSize().padding(horizontal = OtSpacing.lg), horizontalArrangement = Arrangement.spacedBy(OtSpacing.xl)) {
                Column(Modifier.weight(1.15f).fillMaxHeight().padding(bottom = OtSpacing.md)) {
                    AppChip(actions, header.padding(top = OtSpacing.sm))
                    Spacer(Modifier.weight(1f))
                    StatusLine(model, header)
                    capsule(Modifier.height(100.dp))
                }
                Column(Modifier.weight(1f).fillMaxHeight().padding(bottom = OtSpacing.md)) {
                    HeaderTools(model, actions, header.fillMaxWidth().padding(top = OtSpacing.sm))
                    Spacer(Modifier.weight(1f))
                    edit()
                    Spacer(Modifier.height(OtSpacing.md))
                    KeyRow(model, actions)
                }
            }
        } else {
            Column(Modifier.fillMaxSize().padding(horizontal = OtSpacing.md)) {
                Row(header.fillMaxWidth().padding(top = OtSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                    AppChip(actions)
                    HeaderTools(model, actions, Modifier.weight(1f))
                }
                StatusLine(model, header)
                capsule(Modifier.weight(1f))
                Spacer(Modifier.height(OtSpacing.md))
                edit()
                Spacer(Modifier.height(OtSpacing.sm))
                KeyRow(model, actions)
                Spacer(Modifier.height(OtSpacing.sm))
            }
        }
        hold?.let { ChoiceTiles(it) }
        HeldBanner(model.held.takeIf { model.showsHeld && toasts.current == null }, actions, Modifier.align(Alignment.TopCenter).padding(OtSpacing.sm))
        OtToastHost(toasts, Modifier.align(Alignment.TopCenter).padding(OtSpacing.sm))
    }
}

fun KeyboardActions.pick(choice: Choice) = when (choice) {
    is Choice.Speak -> start(choice.mode)
    Choice.AddLanguage -> open(AppLink.TranslationTargets)
}

@Composable
private fun HeaderTools(model: KeyboardModel, actions: KeyboardActions, modifier: Modifier = Modifier) {
    Row(modifier.heightIn(min = 48.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        AnimatedVisibility(
            visible = model.history != EditHistory.Empty,
            enter = fadeIn(tween(OtMotion.STANDARD_MS)),
            exit = fadeOut(tween(OtMotion.FAST_MS)),
        ) {
            Row {
                IconKey(
                    KeyboardIcons.Undo, stringResource(R.string.keyboard_undo), actions::undo, actions,
                    enabled = model.history is EditHistory.Undoable,
                    bare = true,
                    modifier = Modifier.width(48.dp),
                )
                IconKey(
                    KeyboardIcons.Redo, stringResource(R.string.keyboard_redo), actions::redo, actions,
                    enabled = model.history is EditHistory.Redoable,
                    bare = true,
                    modifier = Modifier.width(48.dp),
                )
            }
        }
    }
}

@Composable
private fun StatusLine(model: KeyboardModel, modifier: Modifier = Modifier) {
    val colors = OtTheme.colors
    val session = model.session
    val remaining = (session as? SessionState.Recording)?.remainingMs(rememberElapsedRealtime())
    val nearLimit = remaining != null && remaining <= SessionConfig.WARNING_MS
    val text = when (session) {
        is SessionState.Starting -> stringResource(R.string.keyboard_starting)
        is SessionState.Recording ->
            if (remaining != null && nearLimit) {
                stringResource(R.string.notice_limit_warning, clockText(remaining))
            } else {
                recordingPrompt(session.mode)
            }
        is SessionState.Processing -> ""
        is SessionState.Success -> if (model.held == null) stringResource(successText(session.result.mode)) else ""
        SessionState.Idle, is SessionState.Error -> idleHint(model)
    }
    Box(modifier.fillMaxWidth().heightIn(min = 28.dp), contentAlignment = Alignment.TopCenter) {
        Text(
            text,
            style = OtTheme.type.footnote,
            color = if (nearLimit) colors.warning else colors.textSecondary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (nearLimit) Modifier else Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

@Composable
private fun recordingPrompt(mode: VoiceMode): String = when (mode) {
    VoiceMode.Dictation -> stringResource(R.string.keyboard_listening)
    is VoiceMode.Translation -> stringResource(R.string.keyboard_listening_translate, languageName(mode.target))
    is VoiceMode.Rewrite -> stringResource(
        when (mode.scope) {
            RewriteScope.All -> R.string.keyboard_listening_edit_all
            RewriteScope.Paragraph -> R.string.keyboard_listening_edit_paragraph
            RewriteScope.Selection -> R.string.keyboard_listening_edit_selection
        },
    )
    VoiceMode.HelpMeWrite -> stringResource(R.string.keyboard_listening_write)
}

@Composable
private fun idleHint(model: KeyboardModel): String = when {
    model.readiness != Readiness.Ready -> ""
    model.targets.isEmpty() -> stringResource(R.string.keyboard_hold_hint)
    else -> stringResource(R.string.keyboard_hold_hint_languages, model.targets.joinToString(" · ") { it.value.uppercase() })
}

private fun successText(mode: VoiceMode): Int = when (mode) {
    is VoiceMode.Rewrite -> R.string.keyboard_done_edit
    is VoiceMode.Translation -> R.string.keyboard_done_translate
    VoiceMode.Dictation, VoiceMode.HelpMeWrite -> R.string.keyboard_done_insert
}
