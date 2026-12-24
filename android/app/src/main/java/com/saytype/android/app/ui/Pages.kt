package com.saytype.android.app.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.saytype.android.R
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtTheme

val PAGE_MAX_WIDTH = 640.dp

@Composable
fun TabHeader(title: String, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .padding(start = OtSpacing.page, end = OtSpacing.sm, top = OtSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = OtTheme.type.display,
            color = OtTheme.colors.textPrimary,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        actions()
    }
}

@Composable
fun PushedHeader(title: String, onBack: () -> Unit, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = OtSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(AppIcons.Back, stringResource(R.string.app_back), onBack)
        Text(
            title,
            style = OtTheme.type.headline,
            color = OtTheme.colors.textPrimary,
            modifier = Modifier.weight(1f).padding(horizontal = OtSpacing.xs).semantics { heading() },
        )
        actions()
    }
}

@Composable
fun PushedPage(
    title: String,
    onBack: () -> Unit,
    scroll: ScrollState = rememberScrollState(),
    gap: Dp = OtSpacing.xxl,
    actions: @Composable RowScope.() -> Unit = {},
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    PageSurface {
        PushedHeader(title, onBack, actions = actions)
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scroll)
                .padding(horizontal = OtSpacing.page)
                .padding(top = OtSpacing.md, bottom = OtSpacing.xxl)
                .then(if (footer == null) Modifier.windowInsetsPadding(WindowInsets.navigationBars) else Modifier),
            verticalArrangement = Arrangement.spacedBy(gap),
            content = content,
        )
        if (footer != null) PageFooter(content = footer)
    }
}

@Composable
fun PageSurface(content: @Composable ColumnScope.() -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(OtTheme.colors.bgPrimary)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .widthIn(max = PAGE_MAX_WIDTH)
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding()
                .consumeWindowInsets(WindowInsets.ime),
            content = content,
        )
    }
}

@Composable
fun PageFooter(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = OtSpacing.page)
            .padding(top = OtSpacing.md, bottom = OtSpacing.lg)
            .windowInsetsPadding(WindowInsets.navigationBars),
        verticalArrangement = Arrangement.spacedBy(OtSpacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}
