package com.saytype.android.app.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtTheme

private const val PINNED_FOOTER_MIN_HEIGHT_DP = 480

@Composable
fun ColumnScope.StepBody(
    footer: @Composable ColumnScope.() -> Unit,
    scroll: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val pinned = LocalConfiguration.current.screenHeightDp >= PINNED_FOOTER_MIN_HEIGHT_DP
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = OtSpacing.page)
                .padding(top = OtSpacing.md, bottom = OtSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(OtSpacing.xl),
            content = content,
        )
        if (!pinned) PageFooter(content = footer)
    }
    if (pinned) PageFooter(content = footer)
}

@Composable
fun StepTitle(title: String, body: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(OtSpacing.md)) {
        Text(title, style = OtTheme.type.title, color = OtTheme.colors.textPrimary, modifier = Modifier.semantics { heading() })
        if (body != null) Text(body, style = OtTheme.type.body, color = OtTheme.colors.textPrimary)
    }
}

@Composable
fun NumberedSteps(steps: List<String>, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(OtSpacing.lg)) {
        steps.forEachIndexed { index, step ->
            Row(horizontalArrangement = Arrangement.spacedBy(OtSpacing.md)) {
                Box(
                    Modifier.sizeIn(minWidth = 26.dp, minHeight = 26.dp).clip(CircleShape).background(OtTheme.colors.fillTough),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("${index + 1}", style = OtTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold), color = OtTheme.colors.textPrimary)
                }
                Text(step, style = OtTheme.type.body, color = OtTheme.colors.textPrimary, modifier = Modifier.weight(1f))
            }
        }
    }
}
