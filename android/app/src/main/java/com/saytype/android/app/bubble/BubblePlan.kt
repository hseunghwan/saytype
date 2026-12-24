package com.saytype.android.app.bubble

import com.saytype.android.app.system.SystemStatus

enum class BubbleStep { Overlay, Accessibility, Battery, Ready }

object BubblePlan {
    const val PERMISSIONS = 3

    fun resume(system: SystemStatus, batterySkipped: Boolean): BubbleStep = when {
        !system.overlay -> BubbleStep.Overlay
        !system.accessibility -> BubbleStep.Accessibility
        !system.batteryExempt && !batterySkipped -> BubbleStep.Battery
        else -> BubbleStep.Ready
    }

    fun granted(system: SystemStatus): Int = listOf(system.overlay, system.accessibility, system.batteryExempt).count { it }
}
