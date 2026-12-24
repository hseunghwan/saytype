package com.saytype.android.bubble

import com.saytype.android.core.settings.DockSide
import kotlin.math.roundToInt

data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val centerX: Int get() = (left + right) / 2

    fun grow(by: Int) = Box(left - by, top - by, right + by, bottom + by)

    fun contains(x: Int, y: Int) = x in left until right && y in top until bottom
}

data class Edges(val left: Int, val top: Int, val right: Int, val bottom: Int)

data class BubbleArea(val screen: Box, val safe: Box, val keyboardTop: Int?) {
    val floor: Int get() = minOf(safe.bottom, keyboardTop ?: safe.bottom)

    fun yFor(fraction: Float, height: Int): Int {
        val travel = (safe.height - height).coerceAtLeast(0)
        return clampY(safe.top + (fraction * travel).roundToInt(), height)
    }

    fun fractionFor(y: Int, height: Int): Float {
        val travel = safe.height - height
        return if (travel <= 0) 0f else ((y - safe.top).toFloat() / travel).coerceIn(0f, 1f)
    }

    fun clampX(x: Int, width: Int): Int = x.coerceIn(safe.left, maxOf(safe.left, safe.right - width))

    fun clampY(y: Int, height: Int): Int = y.coerceIn(safe.top, maxOf(safe.top, floor - height))

    fun nearestSide(centerX: Int): DockSide = if (centerX < safe.centerX) DockSide.Left else DockSide.Right

    fun dockedX(side: DockSide, width: Int): Int = when (side) {
        DockSide.Left -> safe.left
        DockSide.Right -> safe.right - width
    }

    fun hideTarget(width: Int, height: Int): Box {
        val left = safe.centerX - width / 2
        val bottom = maxOf(floor, safe.top + height)
        return Box(left, bottom - height, left + width, bottom)
    }

    companion object {
        private const val DOCKED_WIDTH = 0.8f

        fun of(screen: Box, insets: Edges, margin: Int, keyboard: Box?): BubbleArea {
            val safe = Box(
                screen.left + insets.left + margin,
                screen.top + insets.top + margin,
                screen.right - insets.right - margin,
                screen.bottom - insets.bottom - margin,
            )
            val docked = keyboard?.takeIf { it.width >= screen.width * DOCKED_WIDTH && it.top > screen.top && it.top < safe.bottom }
            return BubbleArea(screen, safe, docked?.let { it.top - margin })
        }
    }
}
