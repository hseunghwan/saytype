package com.saytype.android.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.saytype.android.R
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtTheme
import com.saytype.android.design.OtToastState

val LocalToasts = staticCompositionLocalOf<OtToastState> { error("No toast host") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSheet(onDismiss: () -> Unit, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = OtTheme.colors.bgElevated,
        contentColor = OtTheme.colors.textPrimary,
        scrimColor = OtTheme.colors.scrim,
        tonalElevation = 0.dp,
        dragHandle = {
            Box(
                Modifier
                    .padding(vertical = OtSpacing.md)
                    .size(width = 32.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(OtTheme.colors.fillSelected),
            )
        },
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = OtSpacing.lg)) {
            if (title != null) {
                Text(
                    title,
                    style = OtTheme.type.title,
                    modifier = Modifier
                        .padding(horizontal = OtSpacing.page)
                        .padding(bottom = OtSpacing.sm)
                        .semantics { heading() },
                )
            }
            content()
        }
    }
}

@Composable
fun SheetRows(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.padding(horizontal = OtSpacing.xs), content = content)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppDialog(
    title: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    body: String? = null,
    destructive: Boolean = false,
    confirmEnabled: Boolean = true,
    dismiss: String = stringResource(R.string.app_cancel),
    extra: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(OtTheme.colors.bgElevated)
                .verticalScroll(rememberScrollState())
                .padding(start = OtSpacing.xl, end = OtSpacing.xl, top = OtSpacing.xl, bottom = OtSpacing.md),
            verticalArrangement = Arrangement.spacedBy(OtSpacing.md),
        ) {
            Text(title, style = OtTheme.type.headline, color = OtTheme.colors.textPrimary, modifier = Modifier.semantics { heading() })
            if (body != null) Text(body, style = OtTheme.type.body, color = OtTheme.colors.textSecondary)
            content()
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                extra?.invoke()
                TextAction(dismiss, onDismiss)
                TextAction(
                    confirm,
                    onConfirm,
                    color = if (destructive) OtTheme.colors.error else OtTheme.colors.textPrimary,
                    enabled = confirmEnabled,
                )
            }
        }
    }
}
