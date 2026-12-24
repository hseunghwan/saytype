package com.saytype.android.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.saytype.android.R
import com.saytype.android.design.OtRadius
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtTheme

fun Modifier.offsetStart(by: Dp) = offset(x = -by)

@Composable
fun LabeledField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    fieldModifier: Modifier = Modifier,
    placeholder: String? = null,
    helper: String? = null,
    error: String? = null,
    textStyle: TextStyle = OtTheme.type.body,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = OtTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val outline by animateColorAsState(
        when {
            error != null -> colors.error
            focused -> colors.textPrimary
            else -> colors.border
        },
    )
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(OtSpacing.xs + OtSpacing.xxs)) {
        Text(label, Modifier.clearAndSetSemantics {}, style = OtTheme.type.footnote, color = colors.textSecondary)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = fieldModifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = label
                    if (error != null) error(error)
                },
            singleLine = true,
            textStyle = textStyle.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            visualTransformation = visualTransformation,
            interactionSource = interaction,
            decorationBox = { field ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(OtRadius.md))
                        .background(colors.fillThin)
                        .border(if (focused) 1.5.dp else 1.dp, outline, RoundedCornerShape(OtRadius.md))
                        .heightIn(min = 52.dp)
                        .padding(start = OtSpacing.lg, end = if (trailing == null) OtSpacing.lg else OtSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f).padding(vertical = OtSpacing.md)) {
                        if (value.isEmpty() && placeholder != null) Text(placeholder, style = textStyle, color = colors.textTertiary)
                        field()
                    }
                    trailing?.invoke(this)
                }
            },
        )
        val note = error ?: helper
        if (note != null) Text(note, style = OtTheme.type.footnote, color = if (error != null) colors.error else colors.textTertiary)
    }
}

@Composable
fun SearchField(value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    val colors = OtTheme.colors
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth().semantics { contentDescription = placeholder },
        singleLine = true,
        textStyle = OtTheme.type.body.copy(color = colors.textPrimary),
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        decorationBox = { field ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(colors.fillTough)
                    .heightIn(min = 48.dp)
                    .padding(start = OtSpacing.lg),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(OtSpacing.sm),
            ) {
                Icon(AppIcons.Search, null, Modifier.size(20.dp), tint = colors.textTertiary)
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text(placeholder, Modifier.clearAndSetSemantics {}, style = OtTheme.type.body, color = colors.textTertiary)
                    field()
                }
                if (value.isEmpty()) {
                    Box(Modifier.size(OtSpacing.lg))
                } else {
                    IconAction(AppIcons.Close, stringResource(R.string.app_clear_search), { onValueChange("") }, tint = colors.textSecondary)
                }
            }
        },
    )
}
