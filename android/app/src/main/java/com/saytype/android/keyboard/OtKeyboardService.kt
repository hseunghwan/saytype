package com.saytype.android.keyboard

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import com.saytype.android.AppLink
import com.saytype.android.R
import com.saytype.android.open as openLink
import com.saytype.android.core
import com.saytype.android.core.session.RewriteScope
import com.saytype.android.core.session.VoiceMode
import com.saytype.android.core.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class OtKeyboardService : InputMethodService(), KeyboardActions {
    private val owner = KeyboardViewOwner()
    private lateinit var scope: CoroutineScope
    private lateinit var runtime: KeyboardRuntime
    private lateinit var settings: StateFlow<Settings?>
    private var inputView: View? = null
    private var reading: Job? = null
    private var reportedStart: Int? = null

    private val microphoneGranted = MutableStateFlow(false)
    private val content = MutableStateFlow(FieldContent.Empty)
    private val messages = MutableSharedFlow<Int>(extraBufferCapacity = 4)

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = updateVisibility()
    }

    override fun onCreate() {
        super.onCreate()
        scope = MainScope()
        runtime = KeyboardRuntime.get(this)
        settings = core.settingsRepository.settings.stateIn(scope, SharingStarted.Eagerly, null)
        owner.create()
        extendAroundCutout()
        registerReceiver(
            screen,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
            },
        )
    }

    private fun extendAroundCutout() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val window = window.window ?: return
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    override fun onDestroy() {
        runtime.finishSpeaking()
        unregisterReceiver(screen)
        runtime.desk.close()
        runtime.visible.value = false
        owner.destroy()
        scope.cancel()
        super.onDestroy()
    }

    override fun onCreateInputView(): View {
        window.window?.decorView?.let(owner::attach)
        return ComposeView(this).apply {
            setContent {
                val stored by settings.collectAsState()
                val session by core.controller.state.collectAsState()
                val granted by microphoneGranted.collectAsState()
                val field by runtime.desk.field.collectAsState()
                val filled by content.collectAsState()
                val history by runtime.desk.history.collectAsState()
                val held by runtime.desk.held.collectAsState()
                val current = stored ?: Settings()
                KeyboardRoot(
                    model = KeyboardModel(
                        session = session,
                        readiness = Readiness.of(stored, granted, password = field?.traits?.isPassword == true),
                        returnKey = field?.traits?.returnKey ?: ReturnKey.Enter,
                        content = filled,
                        targets = current.translationTargets,
                        history = history,
                        held = held,
                    ),
                    appearance = current.appearance,
                    language = core.uiLanguage(current),
                    window = window.window,
                    levels = core.controller.levels,
                    notices = core.controller.notices,
                    learned = runtime.learned,
                    messages = messages,
                    actions = this@OtKeyboardService,
                )
            }
        }.also { inputView = it }
    }

    override fun onEvaluateFullscreenMode() = false

    /** Android hides soft keyboards while a hardware keyboard is attached, but a hardware keyboard cannot replace voice input. */
    override fun onEvaluateInputViewShown() = true

    override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        val connection = currentInputConnection ?: return
        reportedStart = minOf(attribute.initialSelStart, attribute.initialSelEnd).takeIf { it >= 0 }
        runtime.desk.open(FieldTraits.of(attribute), InputConnectionEditor(connection) { reportedStart }, restarting)
        runtime.desk.resumeHeld()
        readField(delayMs = 0)
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        microphoneGranted.value = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        readField(delayMs = 0)
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        reportedStart = minOf(newSelStart, newSelEnd).takeIf { it >= 0 }
        readField(READ_DELAY_MS)
    }

    private fun readField(delayMs: Long) {
        reading?.cancel()
        reading = scope.launch {
            delay(delayMs)
            content.value = runtime.desk.field.value?.content() ?: FieldContent.Empty
            runtime.desk.observe()
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        runtime.desk.settleEdits()
        super.onFinishInputView(finishingInput)
    }

    override fun onFinishInput() {
        reading?.cancel()
        runtime.desk.close()
        super.onFinishInput()
    }

    override fun onWindowShown() {
        super.onWindowShown()
        owner.show()
        updateVisibility()
    }

    override fun onWindowHidden() {
        owner.hide()
        updateVisibility()
        super.onWindowHidden()
    }

    private fun updateVisibility() {
        runtime.visible.value = isInputViewShown && getSystemService(PowerManager::class.java).isInteractive
    }

    override fun start(mode: VoiceMode) {
        if (mode is VoiceMode.Rewrite && runtime.desk.field.value?.content() == FieldContent.Empty) {
            messages.tryEmit(R.string.keyboard_nothing_to_edit)
            return
        }
        runtime.desk.settleEdits()
        val target = runtime.desk.target(learns = mode == VoiceMode.Dictation) ?: return
        runtime.start(target, mode)
        if (mode == VoiceMode.Rewrite(RewriteScope.All) && target.isPartial) messages.tryEmit(R.string.keyboard_partial_edit)
    }

    override fun stop() = core.controller.stop()

    override fun cancel() = core.controller.cancel()

    override fun retry() = core.controller.retry()

    override fun open(link: AppLink) {
        openLink(link)
        requestHideSelf(0)
    }

    override fun openApp() {
        packageManager.getLaunchIntentForPackage(packageName)?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        requestHideSelf(0)
    }

    override fun pressReturn() {
        val connection = currentInputConnection ?: return
        val info = currentInputEditorInfo ?: return
        when (val key = FieldTraits.of(info).returnKey) {
            ReturnKey.NewLine -> connection.commitText("\n", 1)
            ReturnKey.Enter -> sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
            else -> connection.performEditorAction(key.editorAction)
        }
    }

    private val ReturnKey.editorAction: Int
        get() = when (this) {
            ReturnKey.Go -> EditorInfo.IME_ACTION_GO
            ReturnKey.Search -> EditorInfo.IME_ACTION_SEARCH
            ReturnKey.Send -> EditorInfo.IME_ACTION_SEND
            ReturnKey.Next -> EditorInfo.IME_ACTION_NEXT
            ReturnKey.Previous -> EditorInfo.IME_ACTION_PREVIOUS
            ReturnKey.Done, ReturnKey.NewLine, ReturnKey.Enter -> EditorInfo.IME_ACTION_DONE
        }

    override fun backspace() {
        val field = runtime.desk.field.value ?: return
        if (!field.deleteBackward()) sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
    }

    override fun type(text: String) {
        runtime.desk.field.value?.editor?.commit(text)
    }

    override fun undo() {
        if (!runtime.desk.undo()) messages.tryEmit(R.string.keyboard_undo_failed)
    }

    override fun redo() {
        if (!runtime.desk.redo()) messages.tryEmit(R.string.keyboard_undo_failed)
    }

    override fun insertHeld() {
        if (!runtime.desk.insertHeld()) messages.tryEmit(R.string.keyboard_insert_failed)
    }

    override fun dropHeld() = runtime.desk.dropHeld()

    override fun nextKeyboard() {
        val switched = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            switchToNextInputMethod(false)
        } else {
            window.window?.attributes?.token?.let {
                @Suppress("DEPRECATION")
                getSystemService(InputMethodManager::class.java).switchToNextInputMethod(it, false)
            } == true
        }
        if (switched) vibrateForSwitch() else pickKeyboard()
    }

    private fun vibrateForSwitch() {
        if (settings.value?.haptics == false) return
        val vibrator = getSystemService(Vibrator::class.java)
        val effect = VibrationEffect.createOneShot(SWITCH_VIBRATION_MS, SWITCH_VIBRATION_AMPLITUDE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        } else {
            vibrator.vibrate(effect)
        }
    }

    override fun pickKeyboard() = getSystemService(InputMethodManager::class.java).showInputMethodPicker()

    override fun haptic() {
        if (settings.value?.haptics != false) inputView?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    companion object {
        private const val READ_DELAY_MS = 120L
        private const val SWITCH_VIBRATION_MS = 50L
        private const val SWITCH_VIBRATION_AMPLITUDE = 150
    }
}
