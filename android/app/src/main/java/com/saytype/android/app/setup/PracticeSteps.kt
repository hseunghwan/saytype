package com.saytype.android.app.setup

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.saytype.android.R
import com.saytype.android.app.LocalServices
import com.saytype.android.app.LocalSettings
import com.saytype.android.app.settings.TargetsEditor
import com.saytype.android.app.system.LocalSystemStatus
import com.saytype.android.app.system.SystemScreens
import com.saytype.android.app.ui.AppIcons
import com.saytype.android.app.ui.Copy
import com.saytype.android.app.ui.IconTile
import com.saytype.android.app.ui.NoticeCard
import com.saytype.android.app.ui.RowDivider
import com.saytype.android.app.ui.Scene
import com.saytype.android.app.ui.SceneIllustration
import com.saytype.android.app.ui.StepBody
import com.saytype.android.app.ui.StepTitle
import com.saytype.android.app.ui.Tag
import com.saytype.android.app.ui.TextAction
import com.saytype.android.app.ui.Tone
import com.saytype.android.app.ui.string
import com.saytype.android.core.session.SessionState
import com.saytype.android.core.session.VoiceMode
import com.saytype.android.core.settings.PracticeStep
import com.saytype.android.design.OtPillButton
import com.saytype.android.design.OtRadius
import com.saytype.android.design.OtSection
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtTheme
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterIsInstance

class Gesture(val icon: ImageVector, val label: Copy)

private class Lesson(
    @param:StringRes val title: Int,
    @param:StringRes val say: Int,
    @param:StringRes val success: Int,
    @param:StringRes val start: Int?,
    val gestures: List<Gesture>,
)

private val LESSONS = mapOf(
    PracticeStep.Dictate to Lesson(
        R.string.app_practice_dictate_title,
        R.string.app_practice_dictate_say,
        R.string.app_practice_dictate_done,
        start = null,
        listOf(
            Gesture(AppIcons.Mic, Copy(R.string.app_gesture_tap, R.string.keyboard_talk)),
            Gesture(AppIcons.Bars, Copy(R.string.app_gesture_read)),
            Gesture(AppIcons.Check, Copy(R.string.app_gesture_finish)),
        ),
    ),
    PracticeStep.EditDictation to Lesson(
        R.string.app_practice_edit_title,
        R.string.app_practice_edit_say,
        R.string.app_practice_edit_done,
        start = R.string.app_practice_edit_start,
        listOf(
            Gesture(AppIcons.Edit, Copy(R.string.app_gesture_tap, R.string.keyboard_edit)),
            Gesture(AppIcons.Bars, Copy(R.string.app_gesture_read)),
            Gesture(AppIcons.Check, Copy(R.string.app_gesture_finish)),
        ),
    ),
    PracticeStep.EditSelection to Lesson(
        R.string.app_practice_selection_title,
        R.string.app_practice_selection_say,
        R.string.app_practice_selection_done,
        start = R.string.app_practice_selection_start,
        listOf(
            Gesture(AppIcons.Select, Copy(R.string.app_gesture_select)),
            Gesture(AppIcons.Edit, Copy(R.string.app_gesture_tap_speak, R.string.keyboard_edit_selection)),
            Gesture(AppIcons.Check, Copy(R.string.app_gesture_finish)),
        ),
    ),
    PracticeStep.Translate to Lesson(
        R.string.app_practice_translate_title,
        R.string.app_practice_translate_say,
        R.string.app_practice_translate_done,
        start = null,
        listOf(
            Gesture(AppIcons.Hold, Copy(R.string.app_gesture_hold, R.string.keyboard_talk)),
            Gesture(AppIcons.Swipe, Copy(R.string.app_gesture_slide)),
            Gesture(AppIcons.Bars, Copy(R.string.app_gesture_speak_finish)),
        ),
    ),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.PracticeStepView(step: PracticeStep, onNext: () -> Unit) {
    val services = LocalServices.current
    val context = LocalContext.current
    val system by LocalSystemStatus.current
    val lesson = LESSONS.getValue(step)
    val start = lesson.start?.let { stringResource(it) }.orEmpty()
    val field = rememberTextFieldState(start)
    var voice by remember { mutableStateOf<VoiceMode?>(null) }
    val focus = remember { FocusRequester() }
    val outcome = PracticeOutcome.of(step, start, field.text.toString(), voice)

    fun startOver() {
        voice = null
        field.setTextAndPlaceCursorAtEnd(start)
        focus.requestFocus()
    }

    LaunchedEffect(Unit) {
        services.core.controller.state.drop(1).filterIsInstance<SessionState.Success>().collect { voice = it.result.mode }
    }
    LaunchedEffect(outcome) {
        if (outcome == PracticeOutcome.Spoken) {
            services.update { it.copy(onboarding = it.onboarding.copy(practiceDone = it.onboarding.practiceDone + step)) }
        }
    }

    val scroll = rememberScrollState()
    val typing = WindowInsets.isImeVisible
    LaunchedEffect(typing, scroll.maxValue) { if (typing) scroll.animateScrollTo(scroll.maxValue) }

    StepBody(footer = { PracticeFooter(outcome.canContinue, onNext) }, scroll = scroll) {
        StepTitle(stringResource(lesson.title))
        GestureStrip(lesson.gestures)
        if (!system.keyboardSelected) {
            NoticeCard(
                stringResource(R.string.app_practice_other_keyboard),
                tone = Tone.Warning,
                icon = AppIcons.Keyboard,
                action = stringResource(R.string.app_switch_open),
                onAction = { SystemScreens.keyboardPicker(context) },
            )
        }
        SayCard(stringResource(lesson.say))
        PracticeField(
            field,
            focus,
            onReset = ::startOver.takeIf { field.text.toString() != start },
        )
        if (step == PracticeStep.EditSelection && outcome == PracticeOutcome.Waiting) {
            val part = stringResource(R.string.app_practice_selection_part)
            TextAction(
                stringResource(R.string.app_practice_select_for_me),
                onClick = {
                    val from = field.text.indexOf(part)
                    focus.requestFocus()
                    field.edit { selection = TextRange(from, from + part.length) }
                },
                color = OtTheme.colors.textPrimary,
                icon = AppIcons.Select,
            )
        }
        OutcomeLine(outcome, stringResource(lesson.success))
    }
}

@Composable
fun GestureStrip(gestures: List<Gesture>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth()) {
        gestures.forEachIndexed { index, gesture ->
            Column(
                Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(OtSpacing.xs + OtSpacing.xxs),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StripLink(visible = index > 0, Modifier.padding(end = OtSpacing.xs))
                    IconTile(gesture.icon)
                    StripLink(visible = index < gestures.lastIndex, Modifier.padding(start = OtSpacing.xs))
                }
                Text(
                    gesture.label.string(),
                    style = OtTheme.type.footnote,
                    color = OtTheme.colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = OtSpacing.xs),
                )
            }
        }
    }
}

@Composable
private fun RowScope.StripLink(visible: Boolean, modifier: Modifier) {
    Box(
        modifier
            .weight(1f)
            .height(2.dp)
            .background(if (visible) OtTheme.colors.fillSelected else Color.Transparent),
    )
}

@Composable
private fun SayCard(text: String) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(OtSpacing.lg)) {
        Box(Modifier.width(3.dp).fillMaxHeight().clip(CircleShape).background(OtTheme.colors.textPrimary))
        Column(verticalArrangement = Arrangement.spacedBy(OtSpacing.xs)) {
            Text(stringResource(R.string.app_practice_say), style = OtTheme.type.footnote, color = OtTheme.colors.textSecondary)
            Text(text, style = OtTheme.type.headline, color = OtTheme.colors.textPrimary)
        }
    }
}

@Composable
private fun PracticeField(state: TextFieldState, focus: FocusRequester, onReset: (() -> Unit)?) {
    val colors = OtTheme.colors
    val shape = RoundedCornerShape(OtRadius.lg)
    val label = stringResource(R.string.app_practice_field)
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = OtTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold), color = colors.textSecondary, modifier = Modifier.weight(1f))
            if (onReset != null) TextAction(stringResource(R.string.app_practice_reset), onReset)
        }
        BasicTextField(
            state,
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .border(1.5.dp, if (focused) colors.textPrimary else colors.border, shape)
                .focusRequester(focus)
                .semantics { contentDescription = label },
            interactionSource = interaction,
            textStyle = OtTheme.type.bodyLarge.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.accent),
            decorator = { inner ->
                Box(Modifier.heightIn(min = 96.dp).padding(OtSpacing.lg)) {
                    if (state.text.isEmpty()) {
                        Text(stringResource(R.string.app_practice_empty), style = OtTheme.type.bodyLarge, color = colors.textTertiary)
                    }
                    inner()
                }
            },
        )
    }
}

@Composable
private fun OutcomeLine(outcome: PracticeOutcome, success: String) {
    val text = when (outcome) {
        PracticeOutcome.Waiting -> return
        PracticeOutcome.Spoken -> success
        PracticeOutcome.Typed -> stringResource(R.string.app_practice_typed)
        PracticeOutcome.OtherMode -> stringResource(R.string.app_practice_other_mode)
    }
    val good = outcome == PracticeOutcome.Spoken
    Row(
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(OtSpacing.sm),
    ) {
        Icon(
            if (good) AppIcons.Check else AppIcons.Info,
            null,
            Modifier.size(20.dp),
            tint = if (good) OtTheme.colors.textPrimary else OtTheme.colors.textSecondary,
        )
        Text(text, style = OtTheme.type.body, color = if (good) OtTheme.colors.textPrimary else OtTheme.colors.textSecondary)
    }
}

@Composable
private fun PracticeFooter(canContinue: Boolean, onNext: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OtSpacing.md),
    ) {
        TextAction(stringResource(R.string.app_skip), onNext)
        OtPillButton(stringResource(R.string.app_continue), onNext, Modifier.weight(1f), enabled = canContinue)
    }
}

@Composable
fun ColumnScope.TargetsStep(onNext: () -> Unit) {
    val targets = LocalSettings.current.translationTargets
    StepBody(footer = { PracticeFooter(targets.isNotEmpty(), onNext) }) {
        SceneIllustration(Scene.Translate, height = 160.dp)
        StepTitle(stringResource(R.string.app_setup_targets_title), Copy(R.string.app_targets_intro, R.string.keyboard_talk).string())
        TargetsEditor()
    }
}

private class SummaryItem(val step: PracticeStep, val icon: ImageVector, @param:StringRes val title: Int, val body: Copy)

private val SUMMARY = listOf(
    SummaryItem(PracticeStep.Dictate, AppIcons.Mic, R.string.app_topic_dictate, Copy(R.string.app_summary_dictate, R.string.keyboard_talk)),
    SummaryItem(
        PracticeStep.EditDictation,
        AppIcons.Edit,
        R.string.app_topic_edit,
        Copy(R.string.app_summary_edit, R.string.keyboard_edit, R.string.keyboard_write),
    ),
    SummaryItem(
        PracticeStep.EditSelection,
        AppIcons.Select,
        R.string.app_summary_selection_title,
        Copy(R.string.app_summary_selection, R.string.keyboard_edit_selection),
    ),
    SummaryItem(PracticeStep.Translate, AppIcons.Translate, R.string.app_topic_translate, Copy(R.string.app_summary_translate, R.string.keyboard_talk)),
)

@Composable
fun ColumnScope.SummaryStep(practiced: Set<PracticeStep>, onFinish: () -> Unit) {
    StepBody(
        footer = {
            OtPillButton(stringResource(R.string.app_summary_finish), onFinish, Modifier.fillMaxWidth())
        },
    ) {
        SceneIllustration(Scene.Dictate, height = 160.dp)
        StepTitle(stringResource(R.string.app_summary_title), stringResource(R.string.app_summary_body))
        OtSection {
            SUMMARY.forEachIndexed { index, item ->
                if (index > 0) RowDivider(start = 56.dp)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = OtSpacing.rowInset, vertical = OtSpacing.lg),
                    horizontalArrangement = Arrangement.spacedBy(OtSpacing.lg),
                ) {
                    Icon(item.icon, null, Modifier.padding(top = 2.dp).size(24.dp), tint = OtTheme.colors.textSecondary)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(OtSpacing.xxs)) {
                        Text(stringResource(item.title), style = OtTheme.type.bodyStrong, color = OtTheme.colors.textPrimary)
                        Text(item.body.string(), style = OtTheme.type.body, color = OtTheme.colors.textSecondary)
                        if (item.step in practiced) {
                            Tag(stringResource(R.string.app_summary_practiced), Modifier.padding(top = OtSpacing.xs), icon = AppIcons.Check)
                        }
                    }
                }
            }
        }
    }
}
