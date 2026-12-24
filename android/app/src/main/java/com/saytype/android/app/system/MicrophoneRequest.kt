package com.saytype.android.app.system

import android.Manifest
import android.app.Activity
import android.os.SystemClock
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

enum class MicrophoneAnswer { NotAsked, Denied, Blocked }

@Stable
class MicrophoneRequest(val answer: MicrophoneAnswer, private val ask: () -> Unit, private val openSettings: () -> Unit) {
    fun run() = if (answer == MicrophoneAnswer.Blocked) openSettings() else ask()
}

@Composable
fun rememberMicrophoneRequest(): MicrophoneRequest {
    val activity = LocalActivity.current ?: error("Not in an activity")
    var answer by rememberSaveable { mutableStateOf(MicrophoneAnswer.NotAsked) }
    var askedAt by remember { mutableLongStateOf(0L) }
    var couldExplain by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        val answeredWithoutPrompt = SystemClock.elapsedRealtime() - askedAt < PROMPT_MIN_MS
        answer = when {
            granted -> MicrophoneAnswer.NotAsked
            answeredWithoutPrompt || (couldExplain && !activity.canExplainMicrophone()) -> MicrophoneAnswer.Blocked
            else -> MicrophoneAnswer.Denied
        }
    }
    return MicrophoneRequest(
        answer,
        ask = {
            askedAt = SystemClock.elapsedRealtime()
            couldExplain = activity.canExplainMicrophone()
            launcher.launch(Manifest.permission.RECORD_AUDIO)
        },
        openSettings = { SystemScreens.appInfo(activity) },
    )
}

private const val PROMPT_MIN_MS = 400L

private fun Activity.canExplainMicrophone() = shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)
