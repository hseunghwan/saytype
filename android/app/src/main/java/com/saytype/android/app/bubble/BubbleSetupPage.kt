package com.saytype.android.app.bubble

import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.saytype.android.R
import com.saytype.android.app.LocalServices
import com.saytype.android.app.LocalSettings
import com.saytype.android.app.setup.NotYetSheet
import com.saytype.android.app.setup.SettingsTrip
import com.saytype.android.app.setup.rememberSettingsTrip
import com.saytype.android.app.system.LocalSystemStatus
import com.saytype.android.app.system.SystemScreens
import com.saytype.android.app.system.SystemStatus
import com.saytype.android.app.ui.AppIcons
import com.saytype.android.app.ui.AppSheet
import com.saytype.android.app.ui.LevelProgress
import com.saytype.android.app.ui.NoticeCard
import com.saytype.android.app.ui.NumberedSteps
import com.saytype.android.app.ui.PageSurface
import com.saytype.android.app.ui.PushedHeader
import com.saytype.android.app.ui.Scene
import com.saytype.android.app.ui.SceneIllustration
import com.saytype.android.app.ui.StepBody
import com.saytype.android.app.ui.StepTitle
import com.saytype.android.app.ui.TextAction
import com.saytype.android.design.OtMotion
import com.saytype.android.design.OtPillButton
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtTheme

private class PermissionLook(
    val scene: Scene,
    @param:StringRes val title: Int,
    @param:StringRes val body: Int,
    @param:StringRes val action: Int,
    val steps: List<Int>,
)

private val OVERLAY = PermissionLook(
    Scene.Overlay,
    R.string.app_bubble_overlay_title,
    R.string.app_bubble_overlay_body,
    R.string.app_bubble_overlay_open,
    listOf(R.string.app_bubble_overlay_step_find, R.string.app_bubble_overlay_step, R.string.app_step_return),
)

private val ACCESSIBILITY = PermissionLook(
    Scene.Accessibility,
    R.string.app_bubble_access_title,
    R.string.app_bubble_access_body,
    R.string.app_bubble_access_open,
    listOf(R.string.app_bubble_access_step_find, R.string.app_bubble_access_step_on, R.string.app_step_return),
)

@Composable
fun BubbleSetupPage(onBack: () -> Unit) {
    val services = LocalServices.current
    val context = LocalContext.current
    val system by LocalSystemStatus.current
    var batterySkipped by rememberSaveable { mutableStateOf(false) }
    var disclosing by rememberSaveable { mutableStateOf(false) }
    val step = BubblePlan.resume(system, batterySkipped)
    val overlayTrip = rememberSettingsTrip(SystemStatus::overlay) { SystemScreens.overlay(context) }
    val accessibilityTrip = rememberSettingsTrip(SystemStatus::accessibility) { SystemScreens.accessibility(context) }

    PageSurface {
        PushedHeader(stringResource(R.string.app_bubble_setup), onBack)
        val label = stringResource(R.string.app_setup_progress, step.ordinal + 1, BubbleStep.entries.size)
        LevelProgress(
            BubbleStep.entries.size,
            step.ordinal,
            Modifier.padding(horizontal = OtSpacing.page).padding(bottom = OtSpacing.md).semantics { contentDescription = label },
        )
        Crossfade(step, Modifier.weight(1f), tween(OtMotion.STANDARD_MS)) { shown ->
            Column {
                when (shown) {
                    BubbleStep.Overlay -> Permission(OVERLAY, overlayTrip::start)
                    BubbleStep.Accessibility -> Permission(ACCESSIBILITY, { disclosing = true }) {
                        NoticeCard(
                            stringResource(R.string.app_bubble_restricted),
                            body = stringResource(R.string.app_bubble_restricted_body),
                            icon = AppIcons.Info,
                            action = stringResource(R.string.app_open_app_settings),
                            onAction = { SystemScreens.appInfo(context) },
                        )
                    }
                    BubbleStep.Battery -> BatteryStep(onAllow = { SystemScreens.battery(context) }, onSkip = { batterySkipped = true })
                    BubbleStep.Ready -> ReadyStep(LocalSettings.current.bubbleEnabled) {
                        services.update { it.copy(bubbleEnabled = true, onboarding = it.onboarding.copy(bubbleSetupDone = true)) }
                        onBack()
                    }
                }
            }
        }
    }

    if (disclosing) {
        DisclosureSheet(onDecline = { disclosing = false }) {
            disclosing = false
            accessibilityTrip.start()
        }
    }
    Missed(overlayTrip, OVERLAY, system.overlay)
    Missed(accessibilityTrip, ACCESSIBILITY, system.accessibility)
}

@Composable
private fun Missed(trip: SettingsTrip, look: PermissionLook, granted: Boolean) {
    if (!trip.cameBackEmpty || granted) return
    NotYetSheet(stringResource(R.string.app_bubble_missed), stringResource(R.string.app_bubble_missed_body), stringResource(look.action), trip) {
        NumberedSteps(look.steps.map { stringResource(it) })
    }
}

@Composable
private fun ColumnScope.Permission(look: PermissionLook, onOpen: () -> Unit, extra: (@Composable () -> Unit)? = null) {
    StepBody(footer = { OtPillButton(stringResource(look.action), onOpen, Modifier.fillMaxWidth()) }) {
        SceneIllustration(look.scene)
        StepTitle(stringResource(look.title), stringResource(look.body))
        NumberedSteps(look.steps.map { stringResource(it) })
        extra?.invoke()
    }
}

@Composable
private fun ColumnScope.BatteryStep(onAllow: () -> Unit, onSkip: () -> Unit) {
    StepBody(
        footer = {
            OtPillButton(stringResource(R.string.app_bubble_battery_open), onAllow, Modifier.fillMaxWidth())
            TextAction(stringResource(R.string.app_skip), onSkip)
        },
    ) {
        SceneIllustration(Scene.Battery)
        StepTitle(stringResource(R.string.app_bubble_battery_title), stringResource(R.string.app_bubble_battery_body))
    }
}

@Composable
private fun ColumnScope.ReadyStep(on: Boolean, onFinish: () -> Unit) {
    StepBody(footer = { OtPillButton(stringResource(if (on) R.string.app_done else R.string.app_bubble_ready_action), onFinish, Modifier.fillMaxWidth()) }) {
        SceneIllustration(Scene.BubbleUse)
        StepTitle(stringResource(R.string.app_bubble_ready_title), stringResource(R.string.app_bubble_ready_body))
        NumberedSteps(
            listOf(
                stringResource(R.string.app_topic_bubble_1),
                stringResource(R.string.app_topic_bubble_2),
                stringResource(R.string.app_topic_bubble_3),
            ),
        )
    }
}

@Composable
private fun DisclosureSheet(onDecline: () -> Unit, onAgree: () -> Unit) {
    AppSheet(onDecline, stringResource(R.string.app_disclosure_title)) {
        Column(Modifier.padding(horizontal = OtSpacing.page), verticalArrangement = Arrangement.spacedBy(OtSpacing.lg)) {
            listOf(
                R.string.app_disclosure_reads to R.string.app_disclosure_reads_body,
                R.string.app_disclosure_sends to R.string.app_disclosure_sends_body,
                R.string.app_disclosure_skips to R.string.app_disclosure_skips_body,
                R.string.app_disclosure_off to R.string.app_disclosure_off_body,
            ).forEach { (title, body) ->
                Column(verticalArrangement = Arrangement.spacedBy(OtSpacing.xxs)) {
                    Text(stringResource(title), style = OtTheme.type.bodyStrong, color = OtTheme.colors.textPrimary)
                    Text(stringResource(body), style = OtTheme.type.body, color = OtTheme.colors.textSecondary)
                }
            }
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                OtPillButton(stringResource(R.string.app_disclosure_agree), onAgree, Modifier.fillMaxWidth())
                TextAction(stringResource(R.string.app_disclosure_decline), onDecline)
            }
        }
    }
}
