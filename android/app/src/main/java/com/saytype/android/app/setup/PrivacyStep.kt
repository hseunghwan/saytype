package com.saytype.android.app.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.saytype.android.R
import com.saytype.android.app.ui.AppIcons
import com.saytype.android.app.ui.IconTile
import com.saytype.android.app.ui.StepBody
import com.saytype.android.app.ui.StepTitle
import com.saytype.android.design.OtPillButton
import com.saytype.android.design.OtRadius
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtTheme

@Composable
fun ColumnScope.PrivacyStep(accepted: Boolean, onAccept: () -> Unit) {
    var agreed by rememberSaveable { mutableStateOf(accepted) }
    StepBody(
        footer = {
            ConsentRow(agreed, stringResource(R.string.app_privacy_consent)) { agreed = it }
            OtPillButton(
                stringResource(R.string.app_privacy_accept),
                onAccept,
                Modifier.fillMaxWidth().padding(top = OtSpacing.xs),
                enabled = agreed,
            )
        },
    ) {
        StepTitle(stringResource(R.string.app_privacy_title), stringResource(R.string.app_privacy_body))
        DataPath()
        Text(stringResource(R.string.app_privacy_storage), style = OtTheme.type.footnote, color = OtTheme.colors.textTertiary)
    }
}

@Composable
fun ConsentRow(checked: Boolean, text: String, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(OtRadius.lg))
            .toggleable(checked, role = Role.Checkbox, onValueChange = onChange)
            .padding(vertical = OtSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(OtSpacing.md),
    ) {
        CheckBoxMark(checked)
        Text(text, style = OtTheme.type.body, color = OtTheme.colors.textPrimary, modifier = Modifier.weight(1f))
    }
}

@Composable
fun CheckBoxMark(checked: Boolean) {
    val shape = RoundedCornerShape(OtRadius.xs)
    Box(
        Modifier
            .size(24.dp)
            .clip(shape)
            .background(if (checked) OtTheme.colors.accent else Color.Transparent)
            .border(2.dp, if (checked) OtTheme.colors.accent else OtTheme.colors.textSecondary, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) Icon(AppIcons.Check, null, Modifier.size(18.dp), tint = OtTheme.colors.onAccent)
    }
}

@Composable
private fun DataPath() {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = OtSpacing.xs),
    ) {
        Stop(AppIcons.Phone, stringResource(R.string.app_path_phone), stringResource(R.string.app_path_phone_body))
        Hop(stringResource(R.string.app_path_hop_pc))
        Stop(AppIcons.Computer, stringResource(R.string.app_path_pc), stringResource(R.string.app_path_pc_body))
        Hop(stringResource(R.string.app_path_hop_anthropic))
        Stop(AppIcons.Cloud, stringResource(R.string.app_path_anthropic), stringResource(R.string.app_path_anthropic_body))
    }
}

@Composable
private fun Stop(icon: ImageVector, title: String, body: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(OtSpacing.md)) {
        IconTile(icon)
        Column(Modifier.weight(1f)) {
            Text(title, style = OtTheme.type.bodyStrong, color = OtTheme.colors.textPrimary)
            Text(body, style = OtTheme.type.body, color = OtTheme.colors.textSecondary)
        }
    }
}

@Composable
private fun Hop(label: String) {
    Row(
        Modifier.height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OtSpacing.md),
    ) {
        Box(Modifier.width(40.dp).fillMaxHeight().padding(vertical = OtSpacing.xs), contentAlignment = Alignment.Center) {
            Box(Modifier.width(2.dp).fillMaxHeight().background(OtTheme.colors.fillSelected))
        }
        Text(
            label,
            style = OtTheme.type.footnote,
            color = OtTheme.colors.textSecondary,
            modifier = Modifier.weight(1f).padding(vertical = OtSpacing.md),
        )
    }
}
