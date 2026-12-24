package com.saytype.android.keyboard

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saytype.android.AppLink
import com.saytype.android.R
import com.saytype.android.core.session.ProcessingPhase
import com.saytype.android.core.session.SessionState
import com.saytype.android.core.session.VoiceMode
import com.saytype.android.design.OtMotion
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtTheme
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow

private val CapsuleShape = RoundedCornerShape(28.dp)
private val DISC = 56.dp

private enum class Face { Blocked, Idle, Choosing, Live, Busy }

@Composable
fun VoiceCapsule(
    model: KeyboardModel,
    levels: Flow<FloatArray>,
    hold: Hold?,
    listener: HoldListener,
    actions: KeyboardActions,
    modifier: Modifier = Modifier,
) {
    val keyboard = OtTheme.keyboard
    val session = model.session
    val face = when {
        hold != null -> Face.Choosing
        session is SessionState.Starting || session is SessionState.Recording -> Face.Live
        session is SessionState.Processing -> Face.Busy
        model.readiness != Readiness.Ready -> Face.Blocked
        else -> Face.Idle
    }
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed && face == Face.Idle) 0.98f else 1f, tween(OtMotion.FAST_MS))
    val background by animateColorAsState(
        when (face) {
            Face.Live -> keyboard.live
            Face.Blocked -> keyboard.key
            Face.Idle, Face.Choosing, Face.Busy -> keyboard.talk
        },
        tween(OtMotion.STANDARD_MS),
    )
    val tap: () -> Unit = {
        when (face) {
            Face.Live -> {
                actions.haptic()
                actions.stop()
            }
            Face.Idle -> {
                actions.haptic()
                actions.start(VoiceMode.Dictation)
            }
            Face.Blocked -> model.readiness.page?.let {
                actions.haptic()
                actions.open(it)
            }
            Face.Choosing, Face.Busy -> Unit
        }
    }

    Box(
        modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(CapsuleShape)
            .background(background),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .tapOrHold(tap, listener) { pressed = it }
                .capsuleSemantics(face, model, tap, actions),
        )
        AnimatedContent(
            targetState = face,
            transitionSpec = { fadeIn(tween(OtMotion.STANDARD_MS)) togetherWith fadeOut(tween(OtMotion.FAST_MS)) },
            modifier = Modifier.fillMaxSize(),
            label = "capsule",
        ) { shown ->
            val interactive = shown == Face.Live || shown == Face.Busy
            Box(
                Modifier.fillMaxSize().then(if (interactive) Modifier else Modifier.clearAndSetSemantics {}),
                contentAlignment = Alignment.Center,
            ) {
                when (shown) {
                    Face.Idle -> IdleFace()
                    Face.Blocked -> BlockedFace(model.readiness)
                    Face.Choosing -> hold?.let { ChoosingFace(it) }
                    Face.Live -> LiveFace(session as? SessionState.Recording, levels, actions)
                    Face.Busy -> (session as? SessionState.Processing)?.let { BusyFace(it, actions) }
                }
            }
        }
    }
}

@Composable
private fun Modifier.capsuleSemantics(face: Face, model: KeyboardModel, tap: () -> Unit, actions: KeyboardActions): Modifier {
    val label = when (face) {
        Face.Live -> stringResource(R.string.keyboard_stop)
        Face.Busy -> stringResource(R.string.keyboard_working)
        Face.Blocked -> model.readiness.title?.let { stringResource(it) }.orEmpty()
        Face.Idle, Face.Choosing -> stringResource(R.string.keyboard_talk)
    }
    val options = if (face == Face.Idle) accessibilityActions(Choice.forMic(model.targets), actions) else emptyList()
    return clearAndSetSemantics {
        contentDescription = label
        role = Role.Button
        if (face != Face.Busy) {
            onClick {
                tap()
                true
            }
        }
        if (options.isNotEmpty()) customActions = options
    }
}

@Composable
fun accessibilityActions(choices: List<Choice>, actions: KeyboardActions): List<CustomAccessibilityAction> =
    choices.map { choice ->
        CustomAccessibilityAction(choiceName(choice)) {
            actions.pick(choice)
            true
        }
    }

@Composable
private fun IdleFace() {
    val onTalk = OtTheme.keyboard.onTalk
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(OtSpacing.md)) {
        Disc(KeyboardIcons.Mic, background = onTalk.copy(alpha = 0.14f), tint = onTalk)
        Text(stringResource(R.string.keyboard_talk), style = OtTheme.type.title.copy(fontSize = 22.sp, lineHeight = 28.sp), color = onTalk)
    }
}

@Composable
private fun BlockedFace(readiness: Readiness) {
    val title = readiness.title ?: return
    Row(
        Modifier.padding(horizontal = OtSpacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OtSpacing.md),
    ) {
        Disc(
            when (readiness) {
                Readiness.NoServer -> KeyboardIcons.Server
                Readiness.NoMicrophone -> KeyboardIcons.Mic
                else -> KeyboardIcons.Lock
            },
            background = OtTheme.colors.fillTough,
            tint = OtTheme.keyboard.keyText,
        )
        Column(Modifier.weight(1f, fill = false)) {
            Text(stringResource(title), style = OtTheme.type.bodyStrong, color = OtTheme.keyboard.keyText)
            readiness.action?.let {
                Text(stringResource(it), style = OtTheme.type.footnote, color = OtTheme.colors.textSecondary, textDecoration = TextDecoration.Underline)
            }
        }
    }
}

private val Readiness.title: Int?
    get() = when (this) {
        Readiness.NoServer -> R.string.keyboard_no_server
        Readiness.NoMicrophone -> R.string.keyboard_no_microphone
        Readiness.Password -> R.string.keyboard_password
        Readiness.Loading, Readiness.Ready -> null
    }

private val Readiness.action: Int?
    get() = when (this) {
        Readiness.NoServer -> R.string.keyboard_no_server_action
        Readiness.NoMicrophone -> R.string.keyboard_no_microphone_action
        else -> null
    }

private val Readiness.page: AppLink?
    get() = when (this) {
        Readiness.NoServer -> AppLink.Server
        Readiness.NoMicrophone -> AppLink.Microphone
        else -> null
    }

@Composable
private fun ChoosingFace(hold: Hold) {
    Text(
        releaseHint(hold),
        style = OtTheme.type.bodyStrong,
        color = OtTheme.keyboard.onTalk.copy(alpha = if (hold.active == null) 0.75f else 1f),
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = OtSpacing.lg),
    )
}

@Composable
private fun LiveFace(recording: SessionState.Recording?, levels: Flow<FloatArray>, actions: KeyboardActions) {
    val now = rememberElapsedRealtime()
    CapsuleRow {
        CancelDisc(actions, OtTheme.keyboard.onLive)
        LevelRibbon(levels, OtTheme.keyboard.onLive, Modifier.weight(1f).height(44.dp))
        Text(
            clockText(recording?.let { (now - it.startedAt).coerceAtLeast(0) } ?: 0),
            style = OtTheme.type.bodyStrong.copy(fontFeatureSettings = "tnum"),
            color = OtTheme.keyboard.onLive,
        )
        Disc(KeyboardIcons.Check, background = OtTheme.keyboard.onLive, tint = OtTheme.keyboard.live)
    }
}

@Composable
private fun BusyFace(state: SessionState.Processing, actions: KeyboardActions) {
    CapsuleRow {
        CancelDisc(actions, OtTheme.keyboard.onTalk)
        Column(
            Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(OtSpacing.sm),
        ) {
            Text(
                stringResource(state.label),
                style = OtTheme.type.bodyStrong,
                color = OtTheme.keyboard.onTalk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            WorkingRibbon(OtTheme.keyboard.onTalk, Modifier.size(width = 132.dp, height = 12.dp))
        }
        Box(Modifier.size(DISC))
    }
}

private val SessionState.Processing.label: Int
    get() = if (phase == ProcessingPhase.Transcribing) {
        R.string.keyboard_transcribing
    } else {
        when (mode) {
            VoiceMode.Dictation -> R.string.keyboard_polishing
            is VoiceMode.Translation -> R.string.keyboard_translating
            is VoiceMode.Rewrite -> R.string.keyboard_editing
            VoiceMode.HelpMeWrite -> R.string.keyboard_drafting
        }
    }

@Composable
private fun CapsuleRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = OtSpacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OtSpacing.md),
        content = content,
    )
}

@Composable
private fun Disc(icon: ImageVector, background: Color, tint: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(DISC).clip(CircleShape).background(background), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(26.dp))
    }
}

@Composable
private fun CancelDisc(actions: KeyboardActions, content: Color) {
    val label = stringResource(R.string.keyboard_cancel)
    val cancel = {
        actions.haptic()
        actions.cancel()
    }
    Disc(
        KeyboardIcons.Close,
        background = content.copy(alpha = 0.16f),
        tint = content,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = cancel)
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                onClick {
                    cancel()
                    true
                }
            },
    )
}

private const val RIBBON_BARS = 48
private const val LEVEL_INTERVAL_MS = 100

@Composable
private fun LevelRibbon(levels: Flow<FloatArray>, color: Color, modifier: Modifier = Modifier) {
    val history = remember { FloatArray(RIBBON_BARS) }
    var ticks by remember { mutableIntStateOf(0) }
    val slide = remember { Animatable(0f) }
    LaunchedEffect(levels) {
        levels.collect { bars ->
            history.copyInto(history, destinationOffset = 0, startIndex = 1)
            history[RIBBON_BARS - 1] = (bars.average() * 1.5).toFloat()
            ticks++
        }
    }
    LaunchedEffect(ticks) {
        slide.snapTo(1f)
        slide.animateTo(0f, tween(LEVEL_INTERVAL_MS, easing = LinearEasing))
    }
    Canvas(modifier) {
        val shift = if (ticks == 0) 0f else slide.value
        val step = 5.dp.toPx()
        val visible = (size.width / step).toInt().coerceAtMost(RIBBON_BARS)
        for (i in 0 until visible) {
            val level = history[RIBBON_BARS - 1 - i].coerceIn(0f, 1f)
            bar(size.width - (i + 1 - shift) * step, level, color.copy(alpha = 1f - 0.75f * i / visible))
        }
    }
}

@Composable
private fun WorkingRibbon(color: Color, modifier: Modifier = Modifier) {
    val phase by rememberInfiniteTransition(label = "working").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_100, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
    Canvas(modifier) {
        val step = 6.dp.toPx()
        val count = (size.width / step).toInt()
        for (i in 0 until count) {
            val wave = (0.5 + 0.5 * sin(2 * PI * (i / 11.0 - phase))).toFloat()
            bar((i + 0.5f) * step, wave, color.copy(alpha = 0.3f + 0.7f * wave))
        }
    }
}

private fun DrawScope.bar(x: Float, level: Float, color: Color) {
    val width = 3.dp.toPx()
    val height = (width + (size.height - width) * level).coerceAtLeast(width)
    drawRoundRect(color, Offset(x - width / 2, (size.height - height) / 2), Size(width, height), CornerRadius(width / 2))
}

@Composable
fun rememberElapsedRealtime(): Long {
    val now by produceState(SystemClock.elapsedRealtime()) {
        while (true) {
            value = SystemClock.elapsedRealtime()
            delay(200)
        }
    }
    return now
}

fun clockText(ms: Long): String = String.format(Locale.ROOT, "%d:%02d", ms / 60_000, ms / 1000 % 60)
