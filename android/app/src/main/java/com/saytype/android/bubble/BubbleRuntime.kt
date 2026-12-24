package com.saytype.android.bubble

import android.accessibilityservice.AccessibilityService
import android.app.AppOpsManager
import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.provider.Settings
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.saytype.android.R
import com.saytype.android.open
import com.saytype.android.core
import com.saytype.android.core.audio.RecordingService
import com.saytype.android.core.session.Interaction
import com.saytype.android.core.session.SessionState
import com.saytype.android.core.session.VoiceMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BubbleRuntime(private val service: AccessibilityService) : BubbleActions, BubbleOverlay.Callbacks {
    private val core = service.core
    private val controller = core.controller
    private val scope = MainScope()
    private val reads = Dispatchers.Default.limitedParallelism(1)
    private val refreshes = Channel<Unit>(Channel.CONFLATED)
    private val reader = FocusReader(service)
    private val owner = OverlayOwner()
    private val appOps = service.getSystemService(AppOpsManager::class.java)
    private val keyguard = service.getSystemService(KeyguardManager::class.java)

    private var keyboard: Box? = null
    private var presence = BubblePresence<AccessibilityNodeInfo>()
    private var session: FieldTarget? = null
    private var delivery: Delivery = Delivery.None
    private var deliveryTimeout: Job? = null
    private val face = MutableStateFlow<BubbleFace>(BubbleFace.Idle)

    private val overlay = BubbleOverlay(
        service,
        owner,
        this,
        content = { side ->
            val settings by core.settings.collectAsState()
            val current by face.collectAsState()
            BubbleTheme(settings.appearance, settings.uiLanguage) { BubbleCapsule(current, side, controller.levels, this) }
        },
        hideTargetContent = { captured ->
            val settings by core.settings.collectAsState()
            BubbleTheme(settings.appearance, settings.uiLanguage) { HideTarget(captured) }
        },
    )

    private val overlayPermission = AppOpsManager.OnOpChangedListener { _, _ ->
        turnOnOnce()
        refresh()
    }

    private val busy: Boolean get() = session != null || delivery is Delivery.Undelivered || delivery == Delivery.Copied

    override val canDismiss: Boolean get() = !busy

    override val haptics: Boolean get() = core.settings.value.haptics

    init {
        appOps.startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, service.packageName, overlayPermission)
        turnOnOnce()
        scope.launch {
            for (signal in refreshes) {
                delay(SETTLE_MS)
                val known = presence.field
                val reading = if (busy || conditions().wanted) withContext(reads) { reader.read(known) } else FocusReading(null, null)
                keyboard = reading.keyboard
                presence = presence.focusOn(reading.field)
                render()
            }
        }
        scope.launch {
            while (true) {
                delay(WATCH_MS)
                if (overlay.shown) refresh()
            }
        }
        scope.launch { core.settings.collect { refresh() } }
        scope.launch {
            controller.state.collect { state ->
                if (state == SessionState.Idle) session = null
                render()
            }
        }
        scope.launch {
            controller.state.map { it is SessionState.Recording }.distinctUntilChanged().collect { recording ->
                val mine = recording && session != null
                overlay.keepScreenOn(mine)
                if (mine) keepRecordingInBackground()
            }
        }
    }

    fun refresh() {
        refreshes.trySend(Unit)
    }

    private fun turnOnOnce() {
        if (Settings.canDrawOverlays(service)) core.scope.launch { core.settingsRepository.update { it.withBubbleTurnedOnOnce() } }
    }

    fun relayout() {
        overlay.relayout()
        refresh()
    }

    fun close() {
        scope.cancel()
        appOps.stopWatchingMode(overlayPermission)
        abandonSession()
        overlay.hide()
        owner.destroy()
    }

    override fun onTap() {
        when (face.value) {
            is BubbleFace.Listening -> if (controller.state.value is SessionState.Recording) {
                overlay.haptic(HapticFeedbackConstants.KEYBOARD_TAP)
                controller.stop()
            }
            BubbleFace.Working, BubbleFace.Undelivered, BubbleFace.Copied -> Unit
            else -> start()
        }
    }

    override fun onUndo() {
        overlay.haptic(HapticFeedbackConstants.KEYBOARD_TAP)
        session?.undoLast()
        deliver(Delivery.None)
    }

    override fun onFailureAction(action: FailureAction) {
        when (action) {
            FailureAction.Retry -> controller.retry()
            is FailureAction.Open -> service.open(action.link)
        }
    }

    override fun onCopy() {
        val undelivered = delivery as? Delivery.Undelivered ?: return
        service.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText(service.getString(R.string.app_name), undelivered.text))
        overlay.haptic(HapticFeedbackConstants.KEYBOARD_TAP)
        deliver(Delivery.Copied)
    }

    override fun onHide() = onDismissed()

    override fun onDismissed() {
        presence = presence.dismiss()
        render()
    }

    override fun onDocked(dock: Dock) {
        core.scope.launch {
            core.settingsRepository.update { it.copy(bubbleDockSide = dock.side, bubbleDockY = dock.fraction) }
        }
    }

    private fun start() {
        val field = reader.dictationField(presence.field) ?: return refresh()
        deliver(Delivery.None)
        overlay.haptic(HapticFeedbackConstants.KEYBOARD_TAP)
        val target = FieldTarget(service, reader, field) { text, delivered ->
            deliver(if (delivered) Delivery.Inserted else Delivery.Undelivered(text))
        }
        session = target
        controller.start(target, VoiceMode.Dictation, Interaction.Tap)
    }

    private fun deliver(next: Delivery) {
        delivery = next
        deliveryTimeout?.cancel()
        val lifetime = when (next) {
            is Delivery.Undelivered -> UNDELIVERED_MS
            Delivery.Copied -> COPIED_MS
            Delivery.None, Delivery.Inserted -> null
        }
        deliveryTimeout = lifetime?.let {
            scope.launch {
                delay(it)
                deliver(Delivery.None)
            }
        }
        render()
    }

    private fun render() {
        val conditions = conditions()
        if (!conditions.permitted) abandonSession()
        val state = controller.state.value
        val foreign = session == null && state != SessionState.Idle
        val settings = core.settings.value
        face.value = BubbleFace.of(if (foreign) SessionState.Idle else state, delivery, settings.polishEnabled)
        if (presence.visible(conditions, busy) && !foreign) {
            overlay.show(Dock(settings.bubbleDockSide, settings.bubbleDockY), keyboard)
        } else {
            overlay.hide()
        }
    }

    private fun conditions() = BubbleConditions(
        enabled = core.settings.value.bubbleEnabled,
        overlayAllowed = Settings.canDrawOverlays(service),
        ownKeyboardActive = Settings.Secure.getString(service.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.let(ComponentName::unflattenFromString)?.packageName == service.packageName,
        locked = keyguard.isKeyguardLocked,
    )

    private fun abandonSession() {
        if (session == null) return
        session = null
        controller.cancel()
    }

    private fun keepRecordingInBackground() {
        try {
            RecordingService.start(service, System.currentTimeMillis())
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Recording without a foreground service", e)
        }
    }

    companion object {
        private const val TAG = "OtBubble"
        private const val SETTLE_MS = 100L
        private const val WATCH_MS = 1_000L
        private const val UNDELIVERED_MS = 12_000L
        private const val COPIED_MS = 1_500L
    }
}
