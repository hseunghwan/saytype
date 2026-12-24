package com.saytype.android.design

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.saytype.android.design.OtMotion
import com.saytype.android.design.OtRadius
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtTheme
import kotlinx.coroutines.delay

enum class PillStyle { Primary, Secondary }

@Composable
fun OtPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: PillStyle = PillStyle.Primary,
    enabled: Boolean = true,
) {
    val colors = OtTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val (base, content) = when (style) {
        PillStyle.Primary -> colors.accent to colors.onAccent
        PillStyle.Secondary -> colors.fillTough to colors.textPrimary
    }
    val background by animateColorAsState(if (enabled) base else colors.fillTough, tween(OtMotion.FAST_MS))
    Box(
        modifier
            .heightIn(min = 56.dp)
            .graphicsLayer { alpha = if (pressed) 0.85f else 1f }
            .clip(CircleShape)
            .background(background)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = OtSpacing.xl, vertical = OtSpacing.md),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = OtTheme.type.headline, color = if (enabled) content else colors.textDisabled)
    }
}

@Composable
fun OtSection(
    modifier: Modifier = Modifier,
    title: String? = null,
    content: @Composable () -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        if (title != null) {
            Text(
                title,
                style = OtTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold),
                color = OtTheme.colors.textSecondary,
                modifier = Modifier.padding(bottom = OtSpacing.xs).semantics { heading() },
            )
        }
        Column(Modifier.bleed(OtSpacing.rowInset)) { content() }
    }
}

fun Modifier.bleed(horizontal: Dp): Modifier = layout { measurable, constraints ->
    val extra = horizontal.roundToPx() * 2
    val placeable = measurable.measure(
        constraints.copy(
            minWidth = constraints.minWidth + extra,
            maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + extra else constraints.maxWidth,
        ),
    )
    layout(placeable.width - extra, placeable.height) { placeable.place(-extra / 2, 0) }
}

@Composable
fun OtSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = OtTheme.colors
    val track by animateColorAsState(if (checked) colors.accent else colors.fillSelected, tween(OtMotion.STANDARD_MS))
    val thumbOffset by animateDpAsState(if (checked) 20.dp else 0.dp, tween(OtMotion.STANDARD_MS))
    val thumb = if (checked) colors.onAccent else Color.White
    Box(
        modifier
            .size(width = 52.dp, height = 32.dp)
            .clip(CircleShape)
            .background(if (enabled) track else colors.fillThin)
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(3.dp),
    ) {
        Box(
            Modifier
                .offset(x = thumbOffset)
                .size(26.dp)
                .clip(CircleShape)
                .background(thumb),
        )
    }
}

@Stable
class OtToastState {
    var current by mutableStateOf<OtToast?>(null)
        private set

    fun show(message: String, actionLabel: String? = null, durationMs: Long = 3_000, onAction: () -> Unit = {}) {
        current = OtToast(message, actionLabel, durationMs, onAction)
    }

    fun dismiss() {
        current = null
    }
}

class OtToast internal constructor(
    val message: String,
    val actionLabel: String?,
    val durationMs: Long,
    val onAction: () -> Unit,
)

@Composable
fun OtToastHost(state: OtToastState, modifier: Modifier = Modifier) {
    val toast = state.current
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(toast.durationMs)
            state.dismiss()
        }
    }
    AnimatedVisibility(
        visible = toast != null,
        modifier = modifier,
        enter = fadeIn(tween(OtMotion.STANDARD_MS)) + slideInVertically(tween(OtMotion.STANDARD_MS)) { -it / 2 },
        exit = fadeOut(tween(OtMotion.FAST_MS)) + slideOutVertically(tween(OtMotion.FAST_MS)) { -it / 2 },
    ) {
        val shown = toast ?: return@AnimatedVisibility
        val colors = OtTheme.colors
        Row(
            Modifier
                .clip(RoundedCornerShape(OtRadius.lg))
                .background(colors.action)
                .heightIn(min = 48.dp)
                .padding(vertical = OtSpacing.xs)
                .padding(start = OtSpacing.lg, end = if (shown.actionLabel == null) OtSpacing.lg else OtSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(OtSpacing.sm),
        ) {
            Text(shown.message, style = OtTheme.type.footnote, color = colors.onAction, modifier = Modifier.weight(1f, fill = false))
            if (shown.actionLabel != null) {
                Text(
                    shown.actionLabel,
                    style = OtTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onAction,
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(OtRadius.md))
                        .background(colors.onAction.copy(alpha = 0.14f))
                        .clickable(role = Role.Button) {
                            shown.onAction()
                            state.dismiss()
                        }
                        .wrapContentHeight()
                        .padding(horizontal = OtSpacing.md),
                )
            }
        }
    }
}
