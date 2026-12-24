package com.saytype.android.bubble

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner {
    override val lifecycle = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)
    override val savedStateRegistry get() = savedState.savedStateRegistry

    init {
        savedState.performRestore(null)
        lifecycle.currentState = Lifecycle.State.RESUMED
    }

    fun destroy() {
        lifecycle.currentState = Lifecycle.State.DESTROYED
    }

    fun adopt(view: View) {
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
    }
}

class OverlayWindow(context: Context, private val view: View, extraFlags: Int = 0) {
    private val manager = context.getSystemService(WindowManager::class.java)
    private val params = LayoutParams(
        LayoutParams.WRAP_CONTENT,
        LayoutParams.WRAP_CONTENT,
        LayoutParams.TYPE_APPLICATION_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or
            LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            LayoutParams.FLAG_HARDWARE_ACCELERATED or extraFlags,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) setCanPlayMoveAnimation(false)
    }

    var shown = false
        private set

    fun show() {
        if (shown) return
        shown = try {
            manager.addView(view, params)
            true
        } catch (_: WindowManager.BadTokenException) {
            false
        }
    }

    fun hide() {
        if (!shown) return
        shown = false
        manager.removeViewImmediate(view)
    }

    fun place(x: Int, y: Int, fromRight: Boolean = false) {
        val gravity = Gravity.TOP or if (fromRight) Gravity.RIGHT else Gravity.LEFT
        if (params.x == x && params.y == y && params.gravity == gravity) return
        params.x = x
        params.y = y
        params.gravity = gravity
        update()
    }

    fun keepScreenOn(on: Boolean) {
        val flags = params.flags and LayoutParams.FLAG_KEEP_SCREEN_ON.inv() or if (on) LayoutParams.FLAG_KEEP_SCREEN_ON else 0
        if (params.flags == flags) return
        params.flags = flags
        update()
    }

    private fun update() {
        if (shown) manager.updateViewLayout(view, params)
    }
}
