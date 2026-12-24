package com.saytype.android.keyboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.saytype.android.R
import com.saytype.android.core.language.LanguageCode
import com.saytype.android.core.session.RewriteScope
import com.saytype.android.core.session.VoiceMode
import com.saytype.android.design.OtMotion
import com.saytype.android.design.OtRadius
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtTheme
import java.util.Locale

private val KeyShape = RoundedCornerShape(OtRadius.lg)
private val KEY_HEIGHT = 52.dp
private val KeyArrangement = Arrangement.spacedBy(OtSpacing.sm, Alignment.CenterHorizontally)

@Composable
fun AppChip(actions: KeyboardActions, modifier: Modifier = Modifier) {
    val colors = OtTheme.colors
    val label = stringResource(R.string.keyboard_open_app)
    Box(
        modifier
            .height(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button) {
                actions.haptic()
                actions.openApp()
            }
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                onClick {
                    actions.openApp()
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.padding(horizontal = OtSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(OtSpacing.xs),
        ) {
            Icon(KeyboardIcons.Mic, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.app_name), style = OtTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold), color = colors.textPrimary)
        }
    }
}

@Composable
fun EditButton(model: KeyboardModel, hold: Hold?, listener: HoldListener, actions: KeyboardActions) {
    val colors = OtTheme.colors
    var pressed by remember { mutableStateOf(false) }
    val label = stringResource(model.content.editLabel)
    val enabled = model.canStart
    val options = if (model.content == FieldContent.Empty) emptyList() else accessibilityActions(Choice.ForEdit, actions)
    val background by animateColorAsState(
        if (pressed || hold != null) OtTheme.keyboard.keyPressed else OtTheme.keyboard.key,
        tween(OtMotion.FAST_MS),
    )
    val tap = {
        if (enabled) {
            actions.haptic()
            actions.start(model.editMode)
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(KEY_HEIGHT)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(KeyShape)
            .background(background)
            .tapOrHold(tap, listener) { pressed = it && enabled }
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                if (enabled) {
                    onClick {
                        tap()
                        true
                    }
                    if (options.isNotEmpty()) customActions = options
                } else {
                    disabled()
                }
            }
            .padding(horizontal = OtSpacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OtSpacing.sm, Alignment.CenterHorizontally),
    ) {
        if (hold == null) Icon(KeyboardIcons.Edit, contentDescription = null, tint = OtTheme.keyboard.keyText, modifier = Modifier.size(22.dp))
        Text(
            hold?.let { releaseHint(it) } ?: label,
            style = OtTheme.type.bodyStrong,
            color = OtTheme.keyboard.keyText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val FieldContent.editLabel: Int
    get() = when (this) {
        FieldContent.Empty -> R.string.keyboard_write
        FieldContent.Text -> R.string.keyboard_edit
        FieldContent.Selection -> R.string.keyboard_edit_selection
    }

@Composable
fun KeyRow(model: KeyboardModel, actions: KeyboardActions) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(OtSpacing.sm)) {
        IconKey(
            KeyboardIcons.Globe, stringResource(R.string.keyboard_next), actions::nextKeyboard, actions,
            onLongPress = actions::pickKeyboard,
            longPressLabel = stringResource(R.string.keyboard_picker),
            modifier = Modifier.width(56.dp),
        )
        KeyBox(stringResource(R.string.keyboard_at), { actions.type("@") }, actions, Modifier.width(56.dp)) {
            Text("@", style = OtTheme.type.bodyLarge, color = OtTheme.keyboard.keyText)
        }
        val label = stringResource(model.returnKey.label)
        KeyBox(label, actions::pressReturn, actions, Modifier.weight(1f)) {
            Icon(model.returnKey.icon, contentDescription = null, tint = OtTheme.keyboard.keyText, modifier = Modifier.size(20.dp))
            Text(label, style = OtTheme.type.bodyStrong, color = OtTheme.keyboard.keyText, maxLines = 1)
        }
        BackspaceKey(actions, Modifier.width(72.dp))
    }
}

private val ReturnKey.label: Int
    get() = when (this) {
        ReturnKey.NewLine, ReturnKey.Enter -> R.string.keyboard_return
        ReturnKey.Go -> R.string.keyboard_return_go
        ReturnKey.Search -> R.string.keyboard_return_search
        ReturnKey.Send -> R.string.keyboard_return_send
        ReturnKey.Next -> R.string.keyboard_return_next
        ReturnKey.Done -> R.string.keyboard_return_done
        ReturnKey.Previous -> R.string.keyboard_return_previous
    }

private val ReturnKey.icon: ImageVector
    get() = when (this) {
        ReturnKey.NewLine, ReturnKey.Enter -> KeyboardIcons.NewLine
        ReturnKey.Search -> KeyboardIcons.Search
        ReturnKey.Done -> KeyboardIcons.Check
        ReturnKey.Previous -> KeyboardIcons.Back
        ReturnKey.Go, ReturnKey.Send, ReturnKey.Next -> KeyboardIcons.Forward
    }

@Composable
fun IconKey(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    actions: KeyboardActions,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    bare: Boolean = false,
    onLongPress: (() -> Unit)? = null,
    longPressLabel: String? = null,
) {
    KeyBox(label, onClick, actions, modifier, enabled, bare, onLongPress, longPressLabel) {
        Icon(icon, contentDescription = null, tint = OtTheme.keyboard.keyText, modifier = Modifier.size(22.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KeyBox(
    label: String,
    onClick: () -> Unit,
    actions: KeyboardActions,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    bare: Boolean = false,
    onLongPress: (() -> Unit)? = null,
    longPressLabel: String? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    KeySurface(
        pressed,
        bare,
        modifier
            .alpha(if (enabled) 1f else 0.35f)
            .clip(KeyShape)
            .combinedClickable(
                interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                hapticFeedbackEnabled = false,
                onLongClickLabel = longPressLabel,
                onLongClick = onLongPress?.let {
                    {
                        actions.haptic()
                        it()
                    }
                },
                onClick = {
                    actions.haptic()
                    onClick()
                },
            )
            .semantics(mergeDescendants = true) { contentDescription = label },
        { Row(Modifier.clearAndSetSemantics {}, KeyArrangement, Alignment.CenterVertically, content = content) },
    )
}

@Composable
private fun KeySurface(pressed: Boolean, bare: Boolean, modifier: Modifier, content: @Composable RowScope.() -> Unit) {
    val keyboard = OtTheme.keyboard
    val background by animateColorAsState(
        when {
            pressed -> keyboard.keyPressed
            bare -> Color.Transparent
            else -> keyboard.key
        },
        tween(OtMotion.FAST_MS),
    )
    Row(
        modifier.height(if (bare) 48.dp else KEY_HEIGHT).background(background),
        horizontalArrangement = KeyArrangement,
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun BackspaceKey(actions: KeyboardActions, modifier: Modifier = Modifier) {
    var pressed by remember { mutableStateOf(false) }
    val label = stringResource(R.string.keyboard_backspace)
    KeySurface(
        pressed,
        bare = false,
        modifier
            .clip(KeyShape)
            .repeatWhileHeld({ pressed = it }) {
                actions.haptic()
                actions.backspace()
            }
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                onClick {
                    actions.backspace()
                    true
                }
            },
    ) {
        Icon(KeyboardIcons.Backspace, contentDescription = null, tint = OtTheme.keyboard.keyText, modifier = Modifier.size(22.dp))
    }
}

@Composable
fun ChoiceTiles(hold: Hold) {
    val colors = OtTheme.colors
    val height = with(LocalDensity.current) { hold.anchorTop.toDp() }
    Row(
        Modifier
            .fillMaxWidth()
            .height(height)
            .background(OtTheme.keyboard.surface)
            .padding(OtSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(OtSpacing.sm),
    ) {
        hold.choices.forEach { choice ->
            val active = choice == hold.active
            val background by animateColorAsState(
                if (active) OtTheme.keyboard.live else OtTheme.keyboard.key,
                tween(OtMotion.FAST_MS),
            )
            val content = if (active) OtTheme.keyboard.onLive else OtTheme.keyboard.keyText
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleX = if (active) 1.02f else 1f
                        scaleY = scaleX
                    }
                    .clip(RoundedCornerShape(OtRadius.xl))
                    .background(background)
                    .padding(horizontal = OtSpacing.xs),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                val target = ((choice as? Choice.Speak)?.mode as? VoiceMode.Translation)?.target
                if (target != null) {
                    Text(target.value.uppercase(), style = OtTheme.type.headline, color = content)
                } else {
                    Icon(choice.icon, contentDescription = null, tint = content, modifier = Modifier.size(24.dp))
                }
                Text(
                    if (target != null) languageName(target) else choiceName(choice),
                    style = OtTheme.type.footnote,
                    color = content,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = OtSpacing.xxs),
                )
            }
        }
    }
}

private val Choice.icon: ImageVector
    get() = when (this) {
        Choice.AddLanguage -> KeyboardIcons.Plus
        is Choice.Speak -> when (mode) {
            VoiceMode.Rewrite(RewriteScope.All) -> KeyboardIcons.WholeText
            VoiceMode.Rewrite(RewriteScope.Paragraph) -> KeyboardIcons.Paragraph
            else -> KeyboardIcons.Mic
        }
    }

@Composable
fun choiceName(choice: Choice): String = when (choice) {
    Choice.AddLanguage -> stringResource(R.string.keyboard_choice_add_language)
    is Choice.Speak -> when (val mode = choice.mode) {
        VoiceMode.Dictation, VoiceMode.HelpMeWrite -> stringResource(R.string.keyboard_choice_dictate)
        is VoiceMode.Translation -> stringResource(R.string.keyboard_choice_translate, languageName(mode.target))
        is VoiceMode.Rewrite -> stringResource(
            if (mode.scope == RewriteScope.Paragraph) R.string.keyboard_choice_paragraph else R.string.keyboard_choice_all,
        )
    }
}

@Composable
fun releaseHint(hold: Hold): String = when (val choice = hold.active) {
    null -> stringResource(R.string.keyboard_release_cancel)
    Choice.AddLanguage -> stringResource(R.string.keyboard_release_add_language)
    is Choice.Speak -> when (val mode = choice.mode) {
        VoiceMode.Dictation, VoiceMode.HelpMeWrite -> stringResource(R.string.keyboard_release_dictate)
        is VoiceMode.Translation -> stringResource(R.string.keyboard_release_translate, languageName(mode.target))
        is VoiceMode.Rewrite -> stringResource(
            if (mode.scope == RewriteScope.Paragraph) R.string.keyboard_release_paragraph else R.string.keyboard_release_all,
        )
    }
}

@Composable
fun languageName(code: LanguageCode): String {
    val locale = LocalConfiguration.current.locales[0]
    return Locale.forLanguageTag(code.value).getDisplayName(locale).replaceFirstChar { it.titlecase(locale) }
}

@Composable
fun HeldBanner(held: HeldText?, actions: KeyboardActions, modifier: Modifier = Modifier) {
    val colors = OtTheme.colors
    AnimatedVisibility(
        visible = held != null,
        modifier = modifier,
        enter = fadeIn(tween(OtMotion.STANDARD_MS)),
        exit = fadeOut(tween(OtMotion.FAST_MS)),
    ) {
        Row(
            Modifier
                .clip(RoundedCornerShape(OtRadius.lg))
                .background(colors.action)
                .heightIn(min = 56.dp)
                .padding(start = OtSpacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.keyboard_held), style = OtTheme.type.footnote, color = colors.onAction.copy(alpha = 0.75f), maxLines = 1)
                Text(
                    held?.text.orEmpty(),
                    style = OtTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onAction,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                stringResource(R.string.keyboard_held_insert),
                style = OtTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onAction,
                modifier = Modifier
                    .padding(start = OtSpacing.sm)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(OtRadius.md))
                    .background(colors.onAction.copy(alpha = 0.14f))
                    .clickable(role = Role.Button) {
                        actions.haptic()
                        actions.insertHeld()
                    }
                    .wrapContentHeight()
                    .padding(horizontal = OtSpacing.md),
            )
            val close = stringResource(R.string.keyboard_held_close)
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button) {
                        actions.haptic()
                        actions.dropHeld()
                    }
                    .semantics { contentDescription = close },
                contentAlignment = Alignment.Center,
            ) {
                Icon(KeyboardIcons.Close, contentDescription = null, tint = colors.onAction, modifier = Modifier.size(20.dp))
            }
        }
    }
}
