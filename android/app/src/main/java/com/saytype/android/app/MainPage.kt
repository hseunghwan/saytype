package com.saytype.android.app

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.saytype.android.R
import com.saytype.android.app.dictionary.DictionaryTab
import com.saytype.android.app.history.HistoryTab
import com.saytype.android.app.home.HomeTab
import com.saytype.android.app.server.ServerTab
import com.saytype.android.app.ui.AppIcons
import com.saytype.android.app.ui.PAGE_MAX_WIDTH
import com.saytype.android.app.ui.PageSurface
import com.saytype.android.design.OtMotion
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtTheme

private class TabLook(@StringRes val label: Int, val icon: ImageVector)

private val TAB_LOOKS = mapOf(
    Tab.Home to TabLook(R.string.app_tab_home, AppIcons.Home),
    Tab.History to TabLook(R.string.app_tab_history, AppIcons.History),
    Tab.Dictionary to TabLook(R.string.app_tab_dictionary, AppIcons.Dictionary),
    Tab.Server to TabLook(R.string.app_tab_server, AppIcons.Server),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainPage(tab: Tab, onTab: (Tab) -> Unit, open: (Page) -> Unit) {
    val saved = rememberSaveableStateHolder()
    BackHandler(enabled = tab != Tab.Home) { onTab(Tab.Home) }
    Column(Modifier.fillMaxSize().background(OtTheme.colors.bgPrimary)) {
        Box(Modifier.weight(1f)) {
            Crossfade(tab, animationSpec = tween(OtMotion.FAST_MS)) { shown ->
                saved.SaveableStateProvider(shown.name) {
                    PageSurface {
                        when (shown) {
                            Tab.Home -> HomeTab(open, onTab)
                            Tab.History -> HistoryTab()
                            Tab.Dictionary -> DictionaryTab()
                            Tab.Server -> ServerTab(open)
                        }
                    }
                }
            }
        }
        if (!WindowInsets.isImeVisible) TabBar(tab, onTab)
    }
}

@Composable
private fun TabBar(current: Tab, onTab: (Tab) -> Unit) {
    val colors = OtTheme.colors
    Column(Modifier.fillMaxWidth().background(colors.bgPrimary), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.borderThin))
        Row(
            Modifier
                .widthIn(max = PAGE_MAX_WIDTH)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .selectableGroup(),
        ) {
            TAB_LOOKS.forEach { (tab, look) ->
                val selected = tab == current
                val tint by animateColorAsState(if (selected) colors.accentText else colors.textTertiary, tween(OtMotion.STANDARD_MS))
                val mark by animateDpAsState(if (selected) 24.dp else 0.dp, tween(OtMotion.STANDARD_MS))
                Column(
                    Modifier
                        .weight(1f)
                        .selectable(selected, role = Role.Tab, onClick = { onTab(tab) })
                        .heightIn(min = 60.dp)
                        .padding(bottom = OtSpacing.xs),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(OtSpacing.xs),
                ) {
                    Box(Modifier.size(width = mark, height = 3.dp).clip(CircleShape).background(colors.accent))
                    Icon(look.icon, null, Modifier.padding(top = OtSpacing.xs).size(24.dp), tint = tint)
                    Text(
                        stringResource(look.label),
                        style = OtTheme.type.caption.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
                        color = tint,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
