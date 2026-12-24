package com.saytype.android.app.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.saytype.android.design.OtColors
import com.saytype.android.design.OtRadius
import com.saytype.android.design.OtTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

enum class Scene { Microphone, EnableKeyboard, SwitchKeyboard, Overlay, Accessibility, Battery, Dictate, Edit, Translate, Compose, BubbleUse }

private const val LOOP_MS = 4_800
private const val STILL_TIME = 0.85f
private const val STILL_VOICE = 0.5f

@Composable
fun SceneIllustration(scene: Scene, modifier: Modifier = Modifier, height: Dp = 200.dp) {
    val colors = OtTheme.colors
    val animated = remember { ValueAnimator.areAnimatorsEnabled() }
    val loop = rememberInfiniteTransition()
    val time by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(LOOP_MS, easing = LinearEasing)))
    val voice by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(1_100, easing = FastOutSlowInEasing), RepeatMode.Reverse))
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(OtRadius.xl))
            .background(colors.bgSecondary),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val art = if (animated) Art(this, colors, time, voice) else Art(this, colors, STILL_TIME, STILL_VOICE)
            when (scene) {
                Scene.Microphone -> art.microphone()
                Scene.EnableKeyboard -> art.enableKeyboard()
                Scene.SwitchKeyboard -> art.switchKeyboard()
                Scene.Overlay -> art.overlay()
                Scene.Accessibility -> art.accessibility()
                Scene.Battery -> art.battery()
                Scene.Dictate -> art.dictate()
                Scene.Edit -> art.edit()
                Scene.Translate -> art.translate()
                Scene.Compose -> art.compose()
                Scene.BubbleUse -> art.bubbleUse()
            }
        }
    }
}

private class Art(private val scope: DrawScope, private val colors: OtColors, private val time: Float, private val voice: Float) {
    private val unit = scope.size.height / 200f
    private val midX = scope.size.width / 2
    private val card = if (colors.isDark) colors.bgTertiary else Color.White
    private val ink = colors.textPrimary.copy(alpha = if (colors.isDark) 0.38f else 0.22f)
    private val faint = colors.textPrimary.copy(alpha = if (colors.isDark) 0.18f else 0.1f)
    private val outline = colors.textPrimary.copy(alpha = 0.1f)
    private val mark = colors.textPrimary.copy(alpha = if (colors.isDark) 0.7f else 0.6f)

    private fun x(value: Float) = midX + value * unit

    private fun y(value: Float) = value * unit

    private fun box(left: Float, top: Float, width: Float, height: Float, radius: Float, color: Color, stroke: Color? = null) {
        val corner = CornerRadius(radius * unit)
        val size = Size(width * unit, height * unit)
        scope.drawRoundRect(color, Offset(x(left), y(top)), size, corner)
        if (stroke != null) scope.drawRoundRect(stroke, Offset(x(left), y(top)), size, corner, Stroke(1.2f * unit))
    }

    private fun bar(left: Float, top: Float, width: Float, color: Color = ink, height: Float = 7f) = box(left, top, width, height, height / 2, color)

    private fun dot(cx: Float, cy: Float, radius: Float, color: Color) = scope.drawCircle(color, radius * unit, Offset(x(cx), y(cy)))

    private fun check(cx: Float, cy: Float, size: Float, color: Color) {
        val width = 3f * unit
        scope.drawLine(color, Offset(x(cx - size), y(cy)), Offset(x(cx - size * 0.25f), y(cy + size * 0.7f)), width, StrokeCap.Round)
        scope.drawLine(color, Offset(x(cx - size * 0.25f), y(cy + size * 0.7f)), Offset(x(cx + size), y(cy - size * 0.7f)), width, StrokeCap.Round)
    }

    private fun levels(cx: Float, cy: Float, height: Float, color: Color, active: Boolean = true, count: Int = 5, step: Float = 9f, width: Float = 4.5f) {
        repeat(count) { index ->
            val center = (count - 1) / 2f
            val shape = 1f - abs(index - center) / (center + 1f) * 0.7f
            val beat = if (active) 0.45f + 0.55f * abs(sin((time * 9 + index * 0.37f) * PI.toFloat())) else 0.4f
            val h = (height * shape * beat).coerceAtLeast(width)
            box(cx + (index - center) * step - width / 2, cy - h / 2, width, h, width / 2, color)
        }
    }

    private fun capsule(cx: Float, cy: Float, width: Float = 96f, height: Float = 40f, active: Boolean = true) {
        box(cx - width / 2, cy - height / 2, width, height, height / 2, colors.action)
        levels(cx, cy, height * 0.62f, colors.onAction, active)
    }

    private fun touch(cx: Float, cy: Float, strength: Float) {
        dot(cx, cy, 11f + 9f * strength, mark.copy(alpha = 0.28f * (1f - strength * 0.6f)))
        dot(cx, cy, 8f, mark.copy(alpha = 0.55f))
    }

    private fun phase(from: Float, to: Float) = ((time - from) / (to - from)).coerceIn(0f, 1f).let(FastOutSlowInEasing::transform)

    private fun sheet(top: Float = 26f, height: Float = 200f) = box(-120f, top, 240f, height, 18f, card, outline)

    fun microphone() {
        listOf(1f, 0.66f, 0.33f).forEach { ring ->
            dot(0f, 100f, 44f + ring * (30f + 16f * voice), mark.copy(alpha = 0.1f))
        }
        capsule(0f, 100f, width = 132f, height = 56f)
        listOf(-150f to 62f, -138f to 128f, 150f to 74f, 136f to 136f).forEachIndexed { index, (cx, cy) ->
            val height = 10f + 14f * abs(sin((time * 3 + index * 0.3f) * PI.toFloat()))
            box(cx, cy - height / 2, 4f, height, 2f, mark.copy(alpha = 0.35f))
        }
    }

    fun enableKeyboard() {
        val on = phase(0.35f, 0.45f) * (1f - phase(0.94f, 1f))
        sheet()
        bar(-100f, 44f, 78f, height = 9f)
        listOf(72f, 116f, 160f).forEachIndexed { index, top ->
            val ours = index == 1
            if (ours) box(-108f, top - 4f, 216f, 38f, 12f, mark.copy(alpha = 0.12f))
            box(-98f, top + 3f, 24f, 24f, 8f, if (ours) colors.action else faint)
            if (ours) levels(-86f, top + 15f, 14f, colors.onAction, active = false, step = 4f, width = 2.2f)
            bar(-64f, top + 6f, if (ours) 84f else 66f, if (ours) colors.textPrimary.copy(alpha = 0.6f) else ink)
            bar(-64f, top + 18f, 48f, faint, 5f)
            val state = if (ours) on else 0f
            box(62f, top + 6f, 34f, 19f, 9.5f, lerp(faint, mark, state))
            dot(71.5f + 15f * state, top + 15.5f, 7f, Color.White)
        }
        if (time in 0.2f..0.5f) touch(79f, 131f, phase(0.3f, 0.45f))
    }

    fun switchKeyboard() {
        val chosen = phase(0.35f, 0.42f) * (1f - phase(0.94f, 1f))
        box(-126f, 14f, 252f, 220f, 18f, faint)
        box(-104f, 34f, 208f, 140f, 16f, card, outline)
        bar(-86f, 50f, 92f, height = 9f)
        listOf(76f, 108f, 140f).forEachIndexed { index, top ->
            val selected = when (index) {
                0 -> 1f - chosen
                1 -> chosen
                else -> 0f
            }
            scope.drawCircle(lerp(ink, mark, selected), 8f * unit, Offset(x(-76f), y(top + 6f)), style = Stroke(2.2f * unit))
            if (selected > 0f) dot(-76f, top + 6f, 4.5f * selected, mark)
            bar(-56f, top + 2f, listOf(70f, 104f, 58f)[index], if (index == 1) colors.textPrimary.copy(alpha = 0.6f) else ink, 8f)
        }
        if (time in 0.2f..0.48f) touch(-20f, 114f, phase(0.3f, 0.44f))
    }

    private fun foreignKeyboard(top: Float) {
        box(-120f, top, 240f, 200f - top + 20f, 0f, faint)
        repeat(3) { row ->
            val keys = 10 - row
            val width = 240f / 10.8f
            val start = -(keys * width) / 2
            repeat(keys) { key -> box(start + key * width + 1.5f, top + 8f + row * 22f, width - 3f, 17f, 4f, card) }
        }
    }

    private fun bubble(cx: Float, cy: Float, radius: Float = 20f, active: Boolean = true) {
        dot(cx, cy, radius + 5f + if (active) 5f * voice else 0f, mark.copy(alpha = 0.18f))
        dot(cx, cy, radius, colors.action)
        levels(cx, cy, radius, colors.onAction, active, step = radius * 0.3f, width = radius * 0.15f)
    }

    fun overlay() {
        val show = phase(0.15f, 0.35f) * (1f - phase(0.94f, 1f))
        sheet(top = 20f)
        bar(-100f, 40f, 70f, height = 9f)
        listOf(66f to 180f, 80f to 150f, 94f to 168f).forEach { (top, width) -> bar(-100f, top, width) }
        foreignKeyboard(126f)
        bubble(118f - 14f * show, 96f, 22f * show.coerceAtLeast(0.01f), active = show == 1f)
    }

    fun accessibility() {
        sheet(top = 24f)
        val typed = phase(0.45f, 0.75f)
        listOf(46f, 92f, 138f).forEachIndexed { index, top ->
            val target = index == 1
            box(-100f, top, 200f, 34f, 10f, if (target) mark.copy(alpha = 0.1f) else faint, if (target) mark else null)
            if (target) bar(-86f, top + 13f, 8f + 130f * typed, colors.textPrimary.copy(alpha = 0.6f), 8f) else bar(-86f, top + 14f, 60f)
        }
        val path = PathEffect.dashPathEffect(floatArrayOf(5f * unit, 5f * unit), -time * 80f * unit)
        scope.drawLine(mark, Offset(x(128f), y(109f)), Offset(x(102f), y(109f)), 2f * unit, pathEffect = path)
        bubble(146f, 109f, 18f)
    }

    fun battery() {
        val level = 0.35f + 0.55f * phase(0f, 0.7f) * (1f - phase(0.92f, 1f))
        box(-86f, 56f, 160f, 88f, 20f, card, outline)
        box(78f, 84f, 10f, 32f, 5f, faint)
        box(-76f, 66f, 140f * level, 68f, 12f, mark.copy(alpha = 0.3f))
        bubble(-6f, 100f, 24f)
    }

    private fun squiggle(top: Float, alpha: Float) {
        val color = mark.copy(alpha = alpha)
        repeat(26) { index ->
            val h = 6f + 22f * abs(sin(index * 1.7f + time * 12f)) * (0.5f + 0.5f * abs(sin(index * 0.6f)))
            box(-100f + index * 7.8f, top - h / 2, 3.6f, h, 1.8f, color)
        }
    }

    fun dictate() {
        val heard = phase(0.02f, 0.1f) * (1f - phase(0.42f, 0.5f))
        val written = phase(0.48f, 0.72f) * (1f - phase(0.95f, 1f))
        box(-120f, 24f, 240f, 100f, 16f, card, outline)
        if (heard > 0f) squiggle(74f, heard)
        listOf(190f, 160f, 110f).forEachIndexed { index, width ->
            val part = (written * 3 - index).coerceIn(0f, 1f)
            if (part > 0f) bar(-100f, 48f + index * 20f, width * part, colors.textPrimary.copy(alpha = 0.55f), 8f)
        }
        capsule(0f, 158f, active = heard > 0f)
    }

    fun edit() {
        val spoken = phase(0.05f, 0.12f) * (1f - phase(0.4f, 0.46f))
        val changed = phase(0.46f, 0.6f) * (1f - phase(0.94f, 1f))
        box(-120f, 24f, 240f, 100f, 16f, card, outline)
        bar(-100f, 46f, 180f, height = 8f)
        box(-104f, 62f, 118f + 60f * changed, 22f, 6f, mark.copy(alpha = 0.22f))
        bar(-98f, 69f, 106f + 60f * changed, lerp(ink, mark, changed), 8f)
        bar(-100f, 96f, 130f, height = 8f)
        dot(-70f, 158f, 20f, mark.copy(alpha = 0.16f + 0.2f * spoken))
        scope.drawLine(mark, Offset(x(-77f), y(165f)), Offset(x(-63f), y(151f)), 4f * unit, StrokeCap.Round)
        levels(6f, 158f, 34f, mark.copy(alpha = 0.3f + 0.7f * spoken), active = spoken > 0f, count = 9)
    }

    fun translate() {
        val out = phase(0.35f, 0.6f) * (1f - phase(0.94f, 1f))
        box(-126f, 34f, 150f, 62f, 16f, card, outline)
        bar(-108f, 54f, 108f, height = 8f)
        bar(-108f, 70f, 74f, height = 8f)
        box(-24f, 106f, 150f * (0.4f + 0.6f * out), 62f, 16f, mark.copy(alpha = 0.25f + 0.75f * out))
        bar(-6f, 126f, 112f * out, Color.White, 8f)
        bar(-6f, 142f, 80f * out, Color.White, 8f)
        val dash = PathEffect.dashPathEffect(floatArrayOf(4f * unit, 5f * unit), -time * 90f * unit)
        scope.drawLine(mark, Offset(x(-60f), y(102f)), Offset(x(-60f), y(138f)), 2.4f * unit, pathEffect = dash)
        scope.drawLine(mark, Offset(x(-60f), y(138f)), Offset(x(-32f), y(138f)), 2.4f * unit, pathEffect = dash)
    }

    fun compose() {
        val written = phase(0.4f, 0.8f) * (1f - phase(0.95f, 1f))
        val asking = 1f - phase(0.34f, 0.42f)
        box(-120f, 24f, 240f, 118f, 16f, card, outline)
        listOf(120f, 196f, 184f, 200f, 90f).forEachIndexed { index, width ->
            val part = (written * 5 - index).coerceIn(0f, 1f)
            if (part > 0f) bar(-100f, 42f + index * 18f, width * part, if (index == 0) mark else colors.textPrimary.copy(alpha = 0.5f), 8f)
        }
        if (written == 0f) bar(-100f, 40f, 2.4f, mark.copy(alpha = if (voice > 0.5f) 1f else 0.2f), 14f)
        capsule(0f, 172f, height = 34f, active = asking > 0f)
    }

    fun bubbleUse() {
        val typed = phase(0.5f, 0.75f) * (1f - phase(0.95f, 1f))
        sheet(top = 20f)
        box(-104f, 72f, 180f, 36f, 18f, faint)
        bar(-88f, 86f, 2f + 140f * typed, colors.textPrimary.copy(alpha = 0.55f), 8f)
        bar(-100f, 40f, 90f, height = 8f)
        foreignKeyboard(126f)
        bubble(104f, 90f, 22f, active = time in 0.1f..0.5f)
        if (time < 0.12f || time in 0.44f..0.54f) touch(104f, 90f, voice)
    }
}


@Composable
fun LevelProgress(count: Int, current: Int, modifier: Modifier = Modifier) {
    val colors = OtTheme.colors
    Canvas(modifier.fillMaxWidth().height(18.dp)) {
        val gap = 6.dp.toPx()
        val width = (size.width - gap * (count - 1)) / count
        repeat(count) { index ->
            val height = (if (index == current) 10.dp else 4.dp).toPx()
            drawRoundRect(
                color = if (index <= current) colors.textPrimary else colors.fillSelected,
                topLeft = Offset(index * (width + gap), (size.height - height) / 2),
                size = Size(width, height),
                cornerRadius = CornerRadius(height / 2),
                alpha = if (index < current) 0.4f else 1f,
            )
        }
    }
}

