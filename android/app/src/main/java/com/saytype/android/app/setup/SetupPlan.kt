package com.saytype.android.app.setup

import com.saytype.android.app.system.SystemStatus
import com.saytype.android.core.settings.OnboardingFlags
import com.saytype.android.core.settings.SetupStep

object SetupPlan {
    fun resume(flags: OnboardingFlags, system: SystemStatus): SetupStep {
        if (!flags.privacyAccepted) return SetupStep.Privacy
        return SetupStep.entries.drop(1).firstOrNull { applies(it, system) && it !in flags.setupPassed } ?: SetupStep.Summary
    }

    fun next(step: SetupStep, system: SystemStatus): SetupStep =
        SetupStep.entries.drop(step.ordinal + 1).firstOrNull { applies(it, system) } ?: SetupStep.Summary

    fun previous(step: SetupStep, system: SystemStatus): SetupStep? =
        SetupStep.entries.take(step.ordinal).lastOrNull { applies(it, system) }

    private fun applies(step: SetupStep, system: SystemStatus): Boolean = when (step) {
        SetupStep.Microphone -> !system.microphone
        SetupStep.EnableKeyboard -> !system.keyboardEnabled
        SetupStep.SwitchKeyboard -> system.keyboardEnabled && !system.keyboardSelected
        SetupStep.PracticeDictate, SetupStep.PracticeEdit, SetupStep.PracticeSelection, SetupStep.PracticeTranslate -> system.keyboardEnabled
        SetupStep.Privacy, SetupStep.Server, SetupStep.Targets, SetupStep.Summary -> true
    }
}
