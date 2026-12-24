package com.saytype.android.bubble

import android.content.res.Configuration
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.saytype.android.R
import com.saytype.android.core.language.UiLanguage
import com.saytype.android.core.session.ErrorKind
import com.saytype.android.core.session.SessionState
import com.saytype.android.core.settings.Appearance
import com.saytype.android.core.settings.DockSide
import com.saytype.android.design.FixedFloatingColors
import com.saytype.android.design.OtMotion
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtTheme
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow

interface BubbleActions {
    fun onTap()

    fun onUndo()

    fun onFailureAction(action: FailureAction)

    fun onCopy()

    fun onHide()
}

@Composable
fun BubbleTheme(appearance: Appearance, language: UiLanguage?, content: @Composable () -> Unit) {
    if (language == null) {
        OtTheme(appearance, content)
        return
    }
    val base = LocalContext.current
    val configuration = LocalConfiguration.current
    val localized = remember(base, configuration, language) {
        base.createConfigurationContext(Configuration(configuration).apply { setLocale(Locale.forLanguageTag(language.code)) })
    }
    CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides localized.resources.configuration,
    ) {
        OtTheme(appearance, content)
    }
}

@Composable
fun BubbleCapsule(face: BubbleFace, side: DockSide, levels: Flow<FloatArray>, actions: BubbleActions) {
    val live = face is BubbleFace.Listening
    val fill by animateColorAsState(if (live) FixedFloatingColors.live else FixedFloatingColors.surface, tween(OtMotion.STANDARD_MS))
    val outline by animateColorAsState(
        when {
            face is BubbleFace.Failed || face is BubbleFace.Undelivered -> FixedFloatingColors.error
            live -> FixedFloatingColors.live
            else -> FixedFloatingColors.outline
        },
        tween(OtMotion.STANDARD_MS),
    )
    val entrance = entrance()
    val shape = RoundedCornerShape(BubbleOverlay.CORE_HEIGHT_DP.dp / 2)
    val label = stringResource(face.label)
    val hideLabel = stringResource(R.string.bubble_hide)
    AnimatedContent(
        targetState = face,
        modifier = Modifier
            .graphicsLayer {
                alpha = entrance.value
                scaleX = 0.8f + 0.2f * entrance.value
                scaleY = 0.8f + 0.2f * entrance.value
            }
            .clip(shape)
            .background(fill)
            .border(1.5.dp, outline, shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = actions::onTap,
            )
            .semantics {
                contentDescription = label
                liveRegion = LiveRegionMode.Polite
                if (face == BubbleFace.Idle) {
                    customActions = listOf(
                        CustomAccessibilityAction(hideLabel) {
                            actions.onHide()
                            true
                        },
                    )
                }
            },
        contentKey = { it::class },
        transitionSpec = {
            fadeIn(tween(OtMotion.STANDARD_MS)) togetherWith fadeOut(tween(OtMotion.FAST_MS)) using
                SizeTransform(clip = false) { _, _ -> snap() }
        },
        contentAlignment = Alignment.Center,
    ) { shown ->
        val ink = if (shown is BubbleFace.Listening) FixedFloatingColors.onLive else FixedFloatingColors.ink
        when (shown) {
            BubbleFace.Idle -> Box(Modifier.size(64.dp, BubbleOverlay.CORE_HEIGHT_DP.dp), contentAlignment = Alignment.Center) {
                VoiceMark(ink)
            }
            is BubbleFace.Listening -> Docked(side, core = { StopKey() }) {
                val remaining = remainingSeconds(shown.recording).value
                if (remaining == null) {
                    LevelBars(levels, ink, live = shown.recording != null)
                } else {
                    Label("%d:%02d".format(remaining / 60, remaining % 60), ink)
                }
            }
            BubbleFace.Working -> WorkingSweep(ink)
            is BubbleFace.Done -> Docked(side, core = { Check(ink) }) {
                if (!shown.polished) Label(stringResource(R.string.bubble_inserted_raw), ink)
                Action(stringResource(R.string.bubble_undo), ink, actions::onUndo)
            }
            is BubbleFace.Failed -> Docked(side, core = { Alert() }) {
                Label(stringResource(shown.kind.message), ink)
                shown.action?.let { action -> Action(stringResource(action.label), ink) { actions.onFailureAction(action) } }
            }
            is BubbleFace.Undelivered -> Docked(side, core = { Alert() }) {
                Label(stringResource(R.string.bubble_field_gone), ink)
                Action(stringResource(R.string.bubble_copy), ink, actions::onCopy)
            }
            BubbleFace.Copied -> Docked(side, core = { Check(ink) }) { Label(stringResource(R.string.bubble_copied), ink) }
        }
    }
}

@Composable
fun HideTarget(captured: Boolean) {
    val scale by animateFloatAsState(if (captured) 1f else 0.88f, tween(OtMotion.FAST_MS))
    val fill by animateColorAsState(if (captured) FixedFloatingColors.live else FixedFloatingColors.surface, tween(OtMotion.FAST_MS))
    val ink = if (captured) FixedFloatingColors.onLive else FixedFloatingColors.ink
    val entrance = entrance()
    Row(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = entrance.value
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(fill)
            .border(1.5.dp, FixedFloatingColors.outline, CircleShape)
            .padding(horizontal = OtSpacing.lg),
        horizontalArrangement = Arrangement.spacedBy(OtSpacing.sm, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TuckAwayGlyph(ink)
        Text(
            stringResource(if (captured) R.string.bubble_release_to_hide else R.string.bubble_drop_to_hide),
            style = OtTheme.type.body.copy(fontWeight = FontWeight.SemiBold),
            color = ink,
            maxLines = 2,
        )
    }
}

@Composable
private fun entrance(): Animatable<Float, *> {
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(Unit) { entrance.animateTo(1f, tween(OtMotion.STANDARD_MS)) }
    return entrance
}

@Composable
private fun Docked(side: DockSide, core: @Composable () -> Unit, extension: @Composable RowScope.() -> Unit) {
    val spacing = Arrangement.spacedBy(OtSpacing.sm)
    Row(
        Modifier
            .heightIn(min = BubbleOverlay.CORE_HEIGHT_DP.dp)
            .padding(horizontal = OtSpacing.md, vertical = OtSpacing.sm),
        horizontalArrangement = spacing,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (side == DockSide.Left) core()
        Row(horizontalArrangement = spacing, verticalAlignment = Alignment.CenterVertically, content = extension)
        if (side == DockSide.Right) core()
    }
}

@Composable
private fun Label(text: String, ink: Color) {
    Text(
        text,
        Modifier.widthIn(max = 180.dp),
        style = OtTheme.type.footnote,
        color = ink,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun Action(text: String, ink: Color, onClick: () -> Unit) {
    Text(
        text,
        Modifier
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(ink.copy(alpha = 0.16f))
            .clickable(role = Role.Button, onClick = onClick)
            .wrapContentHeight()
            .padding(horizontal = OtSpacing.md),
        style = OtTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold),
        color = ink,
        maxLines = 1,
    )
}

@Composable
private fun LevelBars(levels: Flow<FloatArray>, color: Color, live: Boolean) {
    val level by levels.collectAsState(FloatArray(0))
    val loudness by animateFloatAsState(if (live) level.maxOrNull() ?: 0f else 0f, tween(100, easing = LinearEasing))
    val ink = color.copy(alpha = if (live) 1f else 0.45f)
    Canvas(Modifier.size(56.dp, 26.dp)) {
        val stroke = 2.dp.toPx()
        val center = (BARS - 1) / 2f
        for (i in 0 until BARS) {
            val own = if (level.isEmpty()) 0f else level[i % level.size]
            val reach = ((loudness * 0.9f + own * 0.5f).coerceAtMost(1f)) * (1 - abs(i - center) / center * 0.55f)
            val half = (size.height - stroke) / 2 * reach
            val x = stroke / 2 + (size.width - stroke) / (BARS - 1) * i
            drawLine(ink, Offset(x, size.height / 2 - half), Offset(x, size.height / 2 + half), stroke, StrokeCap.Round)
        }
    }
}

@Composable
private fun WorkingSweep(ink: Color) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(
            0.96f,
            keyframes {
                durationMillis = 40_000
                0.45f at 2_000
                0.75f at 6_000
                0.9f at 15_000
            },
        )
    }
    val pulse by rememberInfiniteTransition().animateFloat(0.45f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse))
    val fill = ink.copy(alpha = 0.16f)
    Box(
        Modifier
            .size(104.dp, BubbleOverlay.CORE_HEIGHT_DP.dp)
            .drawBehind { drawRect(fill, size = Size(size.width * progress.value, size.height)) },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.graphicsLayer { alpha = pulse }) { VoiceMark(ink) }
    }
}

@Composable
private fun VoiceMark(ink: Color) = Canvas(Modifier.size(26.dp)) {
    val unit = size.width / 24f
    val stroke = 2f * unit
    drawRoundRect(ink, Offset(8.4f * unit, 2.2f * unit), Size(7.2f * unit, 11.4f * unit), CornerRadius(3.6f * unit))
    drawArc(
        ink,
        startAngle = 0f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset(5.2f * unit, 4.6f * unit),
        size = Size(13.6f * unit, 13f * unit),
        style = Stroke(stroke, cap = StrokeCap.Round),
    )
    drawLine(ink, Offset(12f * unit, 17.6f * unit), Offset(12f * unit, 21f * unit), stroke, StrokeCap.Round)
    drawLine(ink, Offset(8.4f * unit, 21f * unit), Offset(15.6f * unit, 21f * unit), stroke, StrokeCap.Round)
}

@Composable
private fun TuckAwayGlyph(ink: Color) = Canvas(Modifier.size(20.dp)) {
    val stroke = 2.dp.toPx()
    val tip = Offset(size.width / 2, size.height * 0.62f)
    drawLine(ink, Offset(size.width / 2, size.height * 0.06f), tip, stroke, StrokeCap.Round)
    drawLine(ink, Offset(size.width * 0.26f, size.height * 0.38f), tip, stroke, StrokeCap.Round)
    drawLine(ink, Offset(size.width * 0.74f, size.height * 0.38f), tip, stroke, StrokeCap.Round)
    drawLine(ink, Offset(size.width * 0.14f, size.height * 0.92f), Offset(size.width * 0.86f, size.height * 0.92f), stroke, StrokeCap.Round)
}

@Composable
private fun StopKey() {
    val disc = FixedFloatingColors.onLive
    val mark = FixedFloatingColors.live
    Glyph {
        drawCircle(disc)
        val side = size.width * 0.38f
        drawRoundRect(mark, Offset((size.width - side) / 2, (size.height - side) / 2), Size(side, side), CornerRadius(side * 0.22f))
    }
}

@Composable
private fun Check(ink: Color) {
    Glyph {
        val stroke = 2.5.dp.toPx()
        val corner = Offset(size.width * 0.42f, size.height * 0.7f)
        drawLine(ink, Offset(size.width * 0.22f, size.height * 0.5f), corner, stroke, StrokeCap.Round)
        drawLine(ink, corner, Offset(size.width * 0.78f, size.height * 0.3f), stroke, StrokeCap.Round)
    }
}

@Composable
private fun Alert() {
    val tint = FixedFloatingColors.error
    Glyph {
        val stroke = 2.5.dp.toPx()
        drawLine(tint, Offset(size.width / 2, size.height * 0.22f), Offset(size.width / 2, size.height * 0.56f), stroke, StrokeCap.Round)
        drawCircle(tint, stroke * 0.62f, Offset(size.width / 2, size.height * 0.77f))
    }
}

@Composable
private fun Glyph(draw: DrawScope.() -> Unit) = Canvas(Modifier.size(28.dp), draw)

@Composable
private fun remainingSeconds(recording: SessionState.Recording?): State<Long?> = produceState<Long?>(null, recording) {
    while (recording?.warned == true) {
        value = (recording.remainingMs(SystemClock.elapsedRealtime()) + 999) / 1000
        delay(200)
    }
}

private val BubbleFace.label: Int
    get() = when (this) {
        BubbleFace.Idle -> R.string.bubble_start
        is BubbleFace.Listening -> R.string.bubble_stop
        BubbleFace.Working -> R.string.bubble_working
        is BubbleFace.Done -> if (polished) R.string.bubble_inserted else R.string.bubble_inserted_raw
        is BubbleFace.Failed -> kind.message
        is BubbleFace.Undelivered -> R.string.bubble_field_gone
        BubbleFace.Copied -> R.string.bubble_copied
    }

private val FailureAction.label: Int
    get() = when (this) {
        FailureAction.Retry -> R.string.bubble_retry
        is FailureAction.Open -> R.string.bubble_open_app
    }

private val ErrorKind.message: Int
    get() = when (this) {
        ErrorKind.AudioFailed -> R.string.error_audio_failed
        ErrorKind.Permission -> R.string.error_permission
        ErrorKind.Network -> R.string.error_network
        ErrorKind.Auth -> R.string.error_auth
        ErrorKind.RecordingLimit -> R.string.error_recording_limit
        ErrorKind.Timeout -> R.string.error_timeout
        ErrorKind.Silent -> R.string.error_silent
        ErrorKind.Unknown -> R.string.error_unknown
    }

private const val BARS = 10
