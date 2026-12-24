package com.saytype.android.bubble

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.EditorInfo
import androidx.annotation.RequiresApi

class OtBubbleService : AccessibilityService() {
    private var runtime: BubbleRuntime? = null

    override fun onServiceConnected() {
        close()
        runtime = BubbleRuntime(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        runtime?.refresh()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        runtime?.relayout()
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    override fun onCreateInputMethod(): InputMethod = object : InputMethod(this) {
        override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
            runtime?.refresh()
        }

        override fun onFinishInput() {
            runtime?.refresh()
        }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        close()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        close()
        super.onDestroy()
    }

    private fun close() {
        runtime?.close()
        runtime = null
    }
}
