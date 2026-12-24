package com.saytype.android.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.saytype.android.app.ui.Tone
import com.saytype.android.design.OtRadius
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtSwitch
import com.saytype.android.design.OtTheme

@Composable
fun IconAction(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = OtTheme.colors.textPrimary,
    enabled: Boolean = true,
) {
    Box(
        modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(
                remember { MutableInteractionSource() },
                ripple(),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = if (enabled) tint else OtTheme.colors.textDisabled)
    }
}

@Composable
fun IconTile(icon: ImageVector, modifier: Modifier = Modifier, tone: Tone = Tone.Neutral, size: Dp = 40.dp) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(tone.background()),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(size * 0.55f), tint = tone.color())
    }
}

@Composable
fun TextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = OtTheme.colors.textSecondary,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val tint = if (enabled) color else OtTheme.colors.textDisabled
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = OtSpacing.md, vertical = OtSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OtSpacing.xs + OtSpacing.xxs, Alignment.CenterHorizontally),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(20.dp), tint = tint)
        Text(text, style = OtTheme.type.bodyStrong, color = tint, textAlign = TextAlign.Center)
    }
}

@Composable
fun SettingRow(
    title: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    subtitle: String? = null,
    value: String? = null,
    titleColor: Color = OtTheme.colors.textPrimary,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 64.dp)
            .padding(horizontal = OtSpacing.rowInset, vertical = OtSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OtSpacing.lg),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(24.dp), tint = OtTheme.colors.textSecondary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(OtSpacing.xxs)) {
            Text(title, style = OtTheme.type.bodyStrong, color = titleColor)
            if (subtitle != null) Text(subtitle, style = OtTheme.type.footnote, color = OtTheme.colors.textSecondary)
        }
        if (value != null) {
            Text(
                value,
                style = OtTheme.type.body,
                color = OtTheme.colors.textSecondary,
                textAlign = TextAlign.End,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 140.dp),
            )
        }
        when {
            trailing != null -> trailing()
            onClick != null -> Icon(AppIcons.Chevron, null, Modifier.size(18.dp), tint = OtTheme.colors.textTertiary)
        }
    }
}

@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    subtitle: String? = null,
) {
    SettingRow(
        title = title,
        onClick = null,
        modifier = modifier.toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange),
        icon = icon,
        subtitle = subtitle,
        trailing = { OtSwitch(checked, onCheckedChange, Modifier.clearAndSetSemantics {}) },
    )
}

@Composable
fun ChoiceRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    Row(
        modifier
            .fillMaxWidth()
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = OtSpacing.rowInset, vertical = OtSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OtSpacing.md),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = if (selected) OtTheme.type.bodyStrong else OtTheme.type.body,
                color = when {
                    !enabled -> OtTheme.colors.textDisabled
                    selected -> OtTheme.colors.accentText
                    else -> OtTheme.colors.textPrimary
                },
            )
            if (subtitle != null) Text(subtitle, style = OtTheme.type.footnote, color = OtTheme.colors.textSecondary)
        }
        if (selected) Icon(AppIcons.Check, null, Modifier.size(24.dp), tint = OtTheme.colors.accentText)
    }
}

@Composable
fun RowDivider(modifier: Modifier = Modifier, start: Dp = OtSpacing.rowInset, end: Dp = OtSpacing.rowInset) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(start = start, end = end)
            .heightIn(min = 1.dp, max = 1.dp)
            .background(OtTheme.colors.borderThin),
    )
}

@Composable
fun Tag(text: String, modifier: Modifier = Modifier, tone: Tone = Tone.Neutral, icon: ImageVector? = null) {
    Row(
        modifier
            .clip(RoundedCornerShape(OtRadius.sm))
            .background(tone.background())
            .padding(horizontal = OtSpacing.sm, vertical = OtSpacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OtSpacing.xs),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(16.dp), tint = tone.color())
        Text(text, style = OtTheme.type.footnote, color = tone.color())
    }
}

@Composable
fun NoticeCard(
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    tone: Tone = Tone.Neutral,
    icon: ImageVector? = null,
    action: String? = null,
    onAction: () -> Unit = {},
    secondary: String? = null,
    onSecondary: () -> Unit = {},
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(OtRadius.lg))
            .background(tone.background())
            .padding(start = OtSpacing.lg, end = OtSpacing.lg, top = OtSpacing.lg, bottom = if (action == null) OtSpacing.lg else OtSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(OtSpacing.md),
    ) {
        if (icon != null) Icon(icon, null, Modifier.padding(top = 2.dp).size(22.dp), tint = tone.color())
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(OtSpacing.xs)) {
            Text(title, style = OtTheme.type.bodyStrong, color = OtTheme.colors.textPrimary)
            if (body != null) Text(body, style = OtTheme.type.body, color = OtTheme.colors.textSecondary)
            if (action != null) {
                Row(Modifier.offsetStart(OtSpacing.md)) {
                    TextAction(action, onAction, color = OtTheme.colors.textPrimary)
                    if (secondary != null) TextAction(secondary, onSecondary)
                }
            }
        }
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = OtSpacing.xl, vertical = OtSpacing.xxxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(OtSpacing.sm),
    ) {
        IconTile(icon, size = 64.dp)
        Text(
            title,
            style = OtTheme.type.headline,
            color = OtTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = OtSpacing.sm),
        )
        Text(body, style = OtTheme.type.body, color = OtTheme.colors.textSecondary, textAlign = TextAlign.Center)
        action?.invoke()
    }
}
