package com.saytype.android.bubble

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.EditorInfo

class FocusReading(val field: AccessibilityNodeInfo?, val keyboard: Box?)

class FocusReader(private val service: AccessibilityService) {
    fun read(known: AccessibilityNodeInfo?) = FocusReading(dictationField(known), keyboard())

    fun dictationField(known: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (known != null && holdsFocus(known)) return known
        val focused = focusedInput() ?: return null
        val field = if (focused.isTextField) focused else focusedDescendant(focused)
        return field?.takeIf { traits(it).acceptsDictation }
    }

    fun holdsFocus(field: AccessibilityNodeInfo): Boolean {
        val focused = focusedInput() ?: return false
        val elsewhere = focused != field && (focused.isTextField || focused.windowId != field.windowId)
        return !elsewhere && field.refresh() && field.isFocused && field.isTextField && traits(field).acceptsDictation
    }

    fun editorFor(node: AccessibilityNodeInfo): EditorInfo? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return service.inputMethod?.currentInputEditorInfo?.takeIf { it.packageName == node.packageName?.toString() }
    }

    private fun focusedInput(): AccessibilityNodeInfo? =
        service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: service.rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)

    private fun focusedDescendant(container: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque(listOf(container))
        repeat(MAX_VISITED) {
            val node = queue.removeFirstOrNull() ?: return null
            if (node.isFocused && node.isTextField) return node
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
        }
        return null
    }

    private fun traits(node: AccessibilityNodeInfo) = FieldTraits(
        packageName = node.packageName?.toString().orEmpty(),
        inputType = node.inputType,
        password = node.isPassword,
        dataSensitive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && node.isAccessibilityDataSensitive,
        noPersonalizedLearning = editorFor(node)
            ?.let { it.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0 } ?: false,
    )

    private fun keyboard(): Box? = service.windows
        .filter { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        .map { window -> Rect().also(window::getBoundsInScreen).toBox() }
        .maxByOrNull { it.width * it.height }

    private val AccessibilityNodeInfo.isTextField: Boolean
        get() = isEnabled && (isEditable || actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_TEXT })

    companion object {
        private const val MAX_VISITED = 500
    }
}
