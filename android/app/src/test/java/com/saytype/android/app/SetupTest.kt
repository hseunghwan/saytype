package com.saytype.android.app

import com.saytype.android.app.bubble.BubblePlan
import com.saytype.android.app.bubble.BubbleStep
import com.saytype.android.app.setup.PracticeOutcome
import com.saytype.android.app.setup.SetupPlan
import com.saytype.android.app.system.SystemStatus
import com.saytype.android.core.language.LanguageCode
import com.saytype.android.core.session.RewriteScope
import com.saytype.android.core.session.VoiceMode
import com.saytype.android.core.settings.OnboardingFlags
import com.saytype.android.core.settings.PracticeStep
import com.saytype.android.core.settings.SetupStep
import org.junit.Assert.assertEquals
import org.junit.Test

class SetupTest {
    private val nothing = SystemStatus()
    private val ready = SystemStatus(microphone = true, keyboardEnabled = true, keyboardSelected = true)

    private fun passed(vararg steps: SetupStep) = OnboardingFlags(privacyAccepted = true, setupPassed = steps.toSet())

    @Test
    fun consentComesFirstWhateverElseIsDone() {
        assertEquals(SetupStep.Privacy, SetupPlan.resume(OnboardingFlags(setupPassed = SetupStep.entries.toSet()), ready))
    }

    @Test
    fun resumesAtTheFirstStepNotPassed() {
        assertEquals(SetupStep.Server, SetupPlan.resume(passed(SetupStep.Privacy), nothing))
        assertEquals(SetupStep.Microphone, SetupPlan.resume(passed(SetupStep.Privacy, SetupStep.Server), nothing))
        assertEquals(
            SetupStep.PracticeEdit,
            SetupPlan.resume(passed(SetupStep.Privacy, SetupStep.Server, SetupStep.PracticeDictate), ready),
        )
        assertEquals(SetupStep.Summary, SetupPlan.resume(passed(*SetupStep.entries.toTypedArray()), ready))
    }

    @Test
    fun grantedPermissionsAreNotAskedForAgain() {
        assertEquals(SetupStep.PracticeDictate, SetupPlan.next(SetupStep.Server, ready))
        assertEquals(SetupStep.Server, SetupPlan.previous(SetupStep.PracticeDictate, ready))
        assertEquals(SetupStep.SwitchKeyboard, SetupPlan.next(SetupStep.Server, ready.copy(keyboardSelected = false)))
    }

    @Test
    fun skippingTheKeyboardSkipsWhatNeedsIt() {
        assertEquals(SetupStep.Targets, SetupPlan.next(SetupStep.EnableKeyboard, nothing))
        assertEquals(SetupStep.Summary, SetupPlan.next(SetupStep.Targets, nothing))
        assertEquals(null, SetupPlan.previous(SetupStep.Privacy, nothing))
    }

    @Test
    fun practiceCountsOnlyTheFeatureItTeaches() {
        fun outcome(step: PracticeStep, voice: VoiceMode?, text: String = "after") = PracticeOutcome.of(step, "before", text, voice)
        assertEquals(PracticeOutcome.Waiting, outcome(PracticeStep.EditDictation, null, "before"))
        assertEquals(PracticeOutcome.Waiting, outcome(PracticeStep.EditDictation, null, " "))
        assertEquals(PracticeOutcome.Typed, outcome(PracticeStep.EditDictation, null))
        assertEquals(PracticeOutcome.Spoken, outcome(PracticeStep.Dictate, VoiceMode.Dictation))
        assertEquals(PracticeOutcome.OtherMode, outcome(PracticeStep.EditSelection, VoiceMode.Rewrite(RewriteScope.All)))
        assertEquals(PracticeOutcome.Spoken, outcome(PracticeStep.EditSelection, VoiceMode.Rewrite(RewriteScope.Selection)))
        assertEquals(PracticeOutcome.Spoken, outcome(PracticeStep.Translate, VoiceMode.Translation(LanguageCode("ja"))))
        assertEquals(PracticeOutcome.OtherMode, outcome(PracticeStep.Translate, VoiceMode.Dictation))
    }

    @Test
    fun bubbleSetupAsksForWhatIsMissing() {
        assertEquals(BubbleStep.Overlay, BubblePlan.resume(nothing, batterySkipped = false))
        assertEquals(BubbleStep.Accessibility, BubblePlan.resume(nothing.copy(overlay = true), batterySkipped = true))
        val granted = nothing.copy(overlay = true, accessibility = true)
        assertEquals(BubbleStep.Battery, BubblePlan.resume(granted, batterySkipped = false))
        assertEquals(BubbleStep.Ready, BubblePlan.resume(granted, batterySkipped = true))
        assertEquals(2, BubblePlan.granted(granted))
    }
}
