package com.saytype.android.app.setup

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.saytype.android.R
import com.saytype.android.app.LocalServices
import com.saytype.android.app.LocalSettings
import com.saytype.android.app.system.LocalSystemStatus
import com.saytype.android.app.ui.AppIcons
import com.saytype.android.app.ui.IconAction
import com.saytype.android.app.ui.LevelProgress
import com.saytype.android.app.ui.PageSurface
import com.saytype.android.core.settings.OnboardingFlags
import com.saytype.android.core.settings.PracticeStep
import com.saytype.android.core.settings.SetupStep
import com.saytype.android.design.OtMotion
import com.saytype.android.design.OtSpacing

@Composable
fun SetupPage(onFinished: () -> Unit) {
    val services = LocalServices.current
    val settings = LocalSettings.current
    val system by LocalSystemStatus.current
    var step by rememberSaveable { mutableStateOf(SetupPlan.resume(settings.onboarding, system)) }

    fun updateFlags(change: (OnboardingFlags) -> OnboardingFlags) = services.update { it.copy(onboarding = change(it.onboarding)) }

    fun advance() {
        val passed = step
        updateFlags { it.copy(setupPassed = it.setupPassed + passed) }
        step = SetupPlan.next(passed, system)
    }

    val previous = SetupPlan.previous(step, system)
    BackHandler(enabled = previous != null) { previous?.let { step = it } }

    PageSurface {
        val label = stringResource(R.string.app_setup_progress, step.ordinal + 1, SetupStep.entries.size)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = OtSpacing.xs, end = OtSpacing.page),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (previous != null) {
                IconAction(AppIcons.Back, stringResource(R.string.app_back), { step = previous })
            } else {
                Box(Modifier.size(OtSpacing.lg))
            }
            LevelProgress(SetupStep.entries.size, step.ordinal, Modifier.weight(1f).semantics { contentDescription = label })
        }
        AnimatedContent(
            step,
            Modifier.weight(1f),
            transitionSpec = {
                val direction = if (targetState > initialState) 1 else -1
                (slideInHorizontally(tween(OtMotion.SHEET_MS)) { direction * it / 8 } + fadeIn(tween(OtMotion.STANDARD_MS))) togetherWith
                    fadeOut(tween(OtMotion.FAST_MS))
            },
        ) { shown ->
            val next = { if (shown == step) advance() }
            Column {
                when (shown) {
                    SetupStep.Privacy -> PrivacyStep(accepted = settings.onboarding.privacyAccepted) {
                        updateFlags { it.copy(privacyAccepted = true) }
                        next()
                    }
                    SetupStep.Server -> ServerStep(next)
                    SetupStep.Microphone -> MicrophoneStep(next)
                    SetupStep.EnableKeyboard -> EnableKeyboardStep(next)
                    SetupStep.SwitchKeyboard -> SwitchKeyboardStep(next)
                    SetupStep.PracticeDictate -> PracticeStepView(PracticeStep.Dictate, next)
                    SetupStep.PracticeEdit -> PracticeStepView(PracticeStep.EditDictation, next)
                    SetupStep.PracticeSelection -> PracticeStepView(PracticeStep.EditSelection, next)
                    SetupStep.Targets -> TargetsStep(next)
                    SetupStep.PracticeTranslate -> PracticeStepView(PracticeStep.Translate, next)
                    SetupStep.Summary -> SummaryStep(settings.onboarding.practiceDone) {
                        updateFlags { it.copy(finished = true) }
                        onFinished()
                    }
                }
            }
        }
    }
}
