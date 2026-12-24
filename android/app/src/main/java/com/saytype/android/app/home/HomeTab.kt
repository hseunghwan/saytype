package com.saytype.android.app.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saytype.android.R
import com.saytype.android.app.LocalServices
import com.saytype.android.app.LocalSettings
import com.saytype.android.app.Page
import com.saytype.android.app.Tab
import com.saytype.android.app.bubble.BubblePlan
import com.saytype.android.app.server.ServerCheck
import com.saytype.android.app.server.ServerProblem
import com.saytype.android.app.server.advice
import com.saytype.android.app.server.title
import com.saytype.android.app.system.LocalSystemStatus
import com.saytype.android.app.system.SystemScreens
import com.saytype.android.app.system.SystemStatus
import com.saytype.android.app.ui.AppIcons
import com.saytype.android.app.ui.IconAction
import com.saytype.android.app.ui.NoticeCard
import com.saytype.android.app.ui.RowDivider
import com.saytype.android.app.ui.Scene
import com.saytype.android.app.ui.SceneIllustration
import com.saytype.android.app.ui.TabHeader
import com.saytype.android.app.ui.Tone
import com.saytype.android.design.OtPillButton
import com.saytype.android.design.OtSection
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtTheme

@Composable
fun HomeTab(open: (Page) -> Unit, onTab: (Tab) -> Unit) {
    val services = LocalServices.current
    val settings = LocalSettings.current
    val system by LocalSystemStatus.current
    val check by services.monitor.check.collectAsStateWithLifecycle()
    var topic by rememberSaveable { mutableStateOf<Topic?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { services.monitor.refresh() }

    Column(Modifier.verticalScroll(rememberScrollState())) {
        TabHeader(stringResource(R.string.app_tab_home)) {
            IconAction(AppIcons.Settings, stringResource(R.string.app_settings), { open(Page.Settings) })
        }
        Column(
            Modifier.fillMaxWidth().padding(horizontal = OtSpacing.page).padding(bottom = OtSpacing.xxl),
            verticalArrangement = Arrangement.spacedBy(OtSpacing.xxl),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(OtSpacing.md)) {
                if (check !is ServerCheck.Failed) ServerPill(check) { onTab(Tab.Server) }
                HomeNotice.of(settings.onboarding.finished, system, check).forEach { Notice(it, open, onTab) }
            }
            StatsCard()
            if (!system.bubbleReady || !settings.onboarding.bubbleSetupDone) BubbleCard(system) { open(Page.BubbleSetup) }
            OtSection(title = stringResource(R.string.app_topics_title)) {
                Topic.entries.forEachIndexed { index, entry ->
                    if (index > 0) RowDivider(start = 56.dp)
                    TopicRow(entry) { topic = entry }
                }
            }
        }
    }
    topic?.let { TopicSheet(it) { topic = null } }
}

@Composable
private fun ServerPill(check: ServerCheck, onClick: () -> Unit) {
    val colors = OtTheme.colors
    Row(
        Modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(colors.fillThin)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = OtSpacing.md, end = OtSpacing.lg, top = OtSpacing.sm, bottom = OtSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OtSpacing.sm),
    ) {
        Icon(if (check is ServerCheck.Ready) AppIcons.Check else AppIcons.Server, null, Modifier.size(20.dp), tint = colors.textPrimary)
        Text(
            stringResource(if (check is ServerCheck.Ready) R.string.app_home_ready else R.string.app_server_checking),
            style = OtTheme.type.bodyStrong,
            color = colors.textPrimary,
        )
    }
}

@Composable
private fun Notice(notice: HomeNotice, open: (Page) -> Unit, onTab: (Tab) -> Unit) {
    val context = LocalContext.current
    val monitor = LocalServices.current.monitor
    when (notice) {
        HomeNotice.SetupUnfinished -> NoticeCard(
            stringResource(R.string.app_notice_setup),
            body = stringResource(R.string.app_notice_setup_body),
            icon = AppIcons.Info,
            action = stringResource(R.string.app_notice_setup_action),
            onAction = { open(Page.Setup) },
        )
        is HomeNotice.Server -> {
            val unreachable = notice.problem == ServerProblem.Unreachable
            NoticeCard(
                stringResource(notice.problem.title()),
                body = stringResource(notice.problem.advice()),
                tone = Tone.Error,
                icon = AppIcons.Server,
                action = stringResource(if (unreachable) R.string.app_try_again else R.string.app_notice_server_action),
                onAction = { if (unreachable) monitor.refresh() else onTab(Tab.Server) },
                secondary = stringResource(R.string.app_notice_server_action).takeIf { unreachable },
                onSecondary = { onTab(Tab.Server) },
            )
        }
        HomeNotice.MicrophoneOff -> NoticeCard(
            stringResource(R.string.app_notice_mic),
            body = stringResource(R.string.app_notice_mic_body),
            tone = Tone.Warning,
            icon = AppIcons.MicOff,
            action = stringResource(R.string.app_mic_allow),
            onAction = { open(Page.Microphone) },
        )
        HomeNotice.KeyboardOff -> NoticeCard(
            stringResource(R.string.app_notice_keyboard),
            body = stringResource(R.string.app_notice_keyboard_body),
            tone = Tone.Warning,
            icon = AppIcons.Keyboard,
            action = stringResource(R.string.app_enable_open),
            onAction = { SystemScreens.keyboards(context) },
        )
    }
}

@Composable
private fun BubbleCard(system: SystemStatus, onOpen: () -> Unit) {
    val granted = BubblePlan.granted(system)
    val colors = OtTheme.colors
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(OtSpacing.lg)) {
        SceneIllustration(Scene.BubbleUse, height = 168.dp)
        Column(verticalArrangement = Arrangement.spacedBy(OtSpacing.sm)) {
            Text(stringResource(R.string.app_bubble_card_title), style = OtTheme.type.headline, color = colors.textPrimary)
            Text(stringResource(R.string.app_bubble_card_body), style = OtTheme.type.body, color = colors.textPrimary)
            Row(
                Modifier.padding(vertical = OtSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(OtSpacing.xs),
            ) {
                repeat(BubblePlan.PERMISSIONS) { index ->
                    Box(
                        Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(if (index < granted) colors.textPrimary else colors.fillSelected),
                    )
                }
                Text(
                    stringResource(R.string.app_bubble_card_progress, granted, BubblePlan.PERMISSIONS),
                    style = OtTheme.type.footnote,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(start = OtSpacing.sm),
                )
            }
            OtPillButton(
                stringResource(if (granted == 0) R.string.app_bubble_card_start else R.string.app_bubble_card_continue),
                onOpen,
                Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun TopicRow(topic: Topic, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 72.dp)
            .padding(horizontal = OtSpacing.rowInset, vertical = OtSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OtSpacing.lg),
    ) {
        Icon(topic.icon, null, Modifier.size(24.dp), tint = OtTheme.colors.textSecondary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(OtSpacing.xxs)) {
            Text(stringResource(topic.title), style = OtTheme.type.bodyStrong, color = OtTheme.colors.textPrimary)
            Text(stringResource(topic.summary), style = OtTheme.type.footnote, color = OtTheme.colors.textSecondary)
        }
        Icon(AppIcons.Chevron, null, Modifier.size(18.dp), tint = OtTheme.colors.textTertiary)
    }
}
