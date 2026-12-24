package com.saytype.android.app.system

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.saytype.android.bubble.OtBubbleService

data class SystemStatus(
    val microphone: Boolean = false,
    val keyboardEnabled: Boolean = false,
    val keyboardSelected: Boolean = false,
    val overlay: Boolean = false,
    val accessibility: Boolean = false,
    val batteryExempt: Boolean = false,
) {
    val bubbleReady: Boolean get() = overlay && accessibility

    companion object {
        fun read(context: Context): SystemStatus {
            val inputMethods = context.getSystemService(InputMethodManager::class.java)
            return SystemStatus(
                microphone = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
                keyboardEnabled = inputMethods.enabledInputMethodList.any { it.packageName == context.packageName },
                keyboardSelected = currentKeyboard(context, inputMethods) == context.packageName,
                overlay = Settings.canDrawOverlays(context),
                accessibility = context.getSystemService(AccessibilityManager::class.java)
                    .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                    .any { ComponentName.unflattenFromString(it.id) == ComponentName(context, OtBubbleService::class.java) },
                batteryExempt = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName),
            )
        }

        private fun currentKeyboard(context: Context, inputMethods: InputMethodManager): String? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                inputMethods.currentInputMethodInfo?.packageName
            } else {
                Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
                    ?.let(ComponentName::unflattenFromString)?.packageName
            }
    }
}

val LocalSystemStatus = staticCompositionLocalOf<State<SystemStatus>> { error("No system status") }

@Composable
fun rememberSystemStatus(): State<SystemStatus> {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val status = remember { mutableStateOf(SystemStatus.read(context)) }
    DisposableEffect(context, lifecycle) {
        val refresh = { status.value = SystemStatus.read(context) }
        val onResume = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh() }
        val onSetting = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = refresh()
        }
        val onAccessibility = AccessibilityManager.AccessibilityStateChangeListener { refresh() }
        val accessibility = context.getSystemService(AccessibilityManager::class.java)
        lifecycle.addObserver(onResume)
        context.contentResolver.registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.DEFAULT_INPUT_METHOD), false, onSetting)
        accessibility.addAccessibilityStateChangeListener(onAccessibility)
        onDispose {
            lifecycle.removeObserver(onResume)
            context.contentResolver.unregisterContentObserver(onSetting)
            accessibility.removeAccessibilityStateChangeListener(onAccessibility)
        }
    }
    return status
}
