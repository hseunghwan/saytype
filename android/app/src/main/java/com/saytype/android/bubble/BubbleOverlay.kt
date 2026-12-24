package com.saytype.android.bubble

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Resources
import android.graphics.Point
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import com.saytype.android.core.settings.DockSide
import com.saytype.android.design.OtMotion
import kotlin.math.hypot

data class Dock(val side: DockSide, val fraction: Float)

class BubbleOverlay(
    service: AccessibilityService,
    owner: OverlayOwner,
    private val callbacks: Callbacks,
    content: @Composable (DockSide) -> Unit,
    hideTargetContent: @Composable (captured: Boolean) -> Unit,
) {
    interface Callbacks {
        val canDismiss: Boolean
        val haptics: Boolean

        fun onDocked(dock: Dock)

        fun onDismissed()
    }

    private sealed interface Motion {
        data object Docked : Motion

        data class Dragging(val fromX: Int, val fromY: Int, val captured: Boolean) : Motion

        data class Settling(val animator: ValueAnimator) : Motion
    }

    private val context = overlayContext(service)
    private val density = context.resources.displayMetrics.density
    private val coreHeight = px(CORE_HEIGHT_DP)
    private val hideWidth = px(HIDE_WIDTH_DP)
    private val hideHeight = px(HIDE_HEIGHT_DP)
    private var dock by mutableStateOf(Dock(DockSide.Right, 0f))
    private var captured by mutableStateOf(false)
    private var keyboard: Box? = null
    private var motion: Motion = Motion.Docked
    private var x = 0
    private var y = 0

    private val root = DragLayout(context).apply {
        owner.adopt(this)
        addView(ComposeView(context).apply { setContent { content(dock.side) } })
        addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) post(::layoutDocked)
        }
    }
    private val bubble = OverlayWindow(context, root)
    private val hideTarget = OverlayWindow(
        context,
        FrameLayout(context).apply {
            owner.adopt(this)
            addView(ComposeView(context).apply { setContent { hideTargetContent(captured) } }, hideWidth, hideHeight)
        },
        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
    )

    val shown: Boolean get() = bubble.shown

    fun show(dock: Dock, keyboard: Box?) {
        this.keyboard = keyboard
        if (motion == Motion.Docked) this.dock = dock
        layoutDocked()
        bubble.show()
    }

    fun hide() {
        cancelMotion()
        bubble.hide()
    }

    fun relayout() {
        cancelMotion()
        layoutDocked()
    }

    fun keepScreenOn(on: Boolean) = bubble.keepScreenOn(on)

    fun haptic(constant: Int) {
        if (callbacks.haptics) root.performHapticFeedback(constant)
    }

    private fun px(dp: Int) = (dp * density).toInt()

    private fun cancelMotion() {
        val current = motion
        motion = Motion.Docked
        if (current is Motion.Settling) current.animator.cancel()
        endHideTarget()
    }

    private fun endHideTarget() {
        hideTarget.hide()
        captured = false
        root.alpha = 1f
    }

    private fun layoutDocked() {
        if (motion != Motion.Docked) return
        val area = area()
        x = area.dockedX(dock.side, root.width)
        y = area.clampY(area.yFor(dock.fraction, coreHeight), maxOf(root.height, coreHeight))
        if (dock.side == DockSide.Right) {
            bubble.place(area.screen.right - area.safe.right, y, fromRight = true)
        } else {
            bubble.place(x, y)
        }
    }

    private fun moveTo(nextX: Int, nextY: Int) {
        x = nextX
        y = nextY
        bubble.place(x, y)
    }

    private fun startDrag() {
        val current = motion
        motion = Motion.Dragging(x, y, captured = false)
        if (current is Motion.Settling) current.animator.cancel()
        haptic(HapticFeedbackConstants.LONG_PRESS)
        if (callbacks.canDismiss) {
            val target = area().hideTarget(hideWidth, hideHeight)
            hideTarget.place(target.left, target.top)
            hideTarget.show()
        }
    }

    private fun drag(dx: Int, dy: Int) {
        val current = motion as? Motion.Dragging ?: return
        val area = area()
        moveTo(area.clampX(current.fromX + dx, root.width), area.clampY(current.fromY + dy, root.height))
        val inside = hideTarget.shown && area.hideTarget(hideWidth, hideHeight).grow(px(CAPTURE_DP))
            .contains(x + root.width / 2, y + root.height / 2)
        if (inside == current.captured) return
        motion = current.copy(captured = inside)
        captured = inside
        root.alpha = if (inside) 0f else 1f
        if (inside) haptic(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    private fun endDrag() {
        val current = motion as? Motion.Dragging ?: return
        if (current.captured) {
            callbacks.onDismissed()
            return
        }
        endHideTarget()
        val area = area()
        dock = Dock(area.nearestSide(x + root.width / 2), area.fractionFor(y, coreHeight))
        callbacks.onDocked(dock)
        settle(area.dockedX(dock.side, root.width))
    }

    private fun settle(to: Int) {
        val animator = ValueAnimator.ofInt(x, to).setDuration(OtMotion.STANDARD_MS.toLong())
        val settling = Motion.Settling(animator)
        motion = settling
        animator.interpolator = DecelerateInterpolator()
        animator.addUpdateListener {
            if (motion != settling) return@addUpdateListener
            moveTo(it.animatedValue as Int, y)
            if (it.animatedFraction == 1f) {
                motion = Motion.Docked
                layoutDocked()
            }
        }
        animator.start()
    }

    private fun area(): BubbleArea {
        val manager = context.getSystemService(WindowManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = manager.maximumWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
            )
            val edges = Edges(insets.left, insets.top, insets.right, insets.bottom)
            return BubbleArea.of(metrics.bounds.toBox(), edges, px(MARGIN_DP), keyboard)
        }
        @Suppress("DEPRECATION")
        val size = Point().also(manager.defaultDisplay::getRealSize)
        val edges = Edges(0, systemDimension("status_bar_height"), 0, systemDimension("navigation_bar_height"))
        return BubbleArea.of(Box(0, 0, size.x, size.y), edges, px(MARGIN_DP), keyboard)
    }

    private fun systemDimension(name: String): Int {
        val resources = Resources.getSystem()
        val id = resources.getIdentifier(name, "dimen", "android")
        return if (id == 0) 0 else resources.getDimensionPixelSize(id)
    }

    private inner class DragLayout(context: Context) : FrameLayout(context) {
        private val slop = maxOf(ViewConfiguration.get(context).scaledTouchSlop, px(DRAG_SLOP_DP))
        private var downX = 0f
        private var downY = 0f

        override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                }
                MotionEvent.ACTION_MOVE -> if (hypot(event.rawX - downX, event.rawY - downY) > slop) {
                    startDrag()
                    return true
                }
            }
            return false
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> drag((event.rawX - downX).toInt(), (event.rawY - downY).toInt())
                MotionEvent.ACTION_UP -> endDrag()
                MotionEvent.ACTION_CANCEL -> relayout()
            }
            return true
        }
    }

    companion object {
        const val CORE_HEIGHT_DP = 48
        private const val HIDE_WIDTH_DP = 208
        private const val HIDE_HEIGHT_DP = 64
        private const val MARGIN_DP = 8
        private const val CAPTURE_DP = 20
        private const val DRAG_SLOP_DP = 12

        private fun overlayContext(service: AccessibilityService): Context {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return service
            val display = service.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
            return service.createDisplayContext(display)
                .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        }
    }
}

internal fun Rect.toBox() = Box(left, top, right, bottom)
