package com.saytype.android.app.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.saytype.android.BuildConfig
import com.saytype.android.R
import com.saytype.android.app.Page
import com.saytype.android.app.ui.AppIcons
import com.saytype.android.app.ui.PushedPage
import com.saytype.android.app.ui.RowDivider
import com.saytype.android.app.ui.SettingRow
import com.saytype.android.app.ui.StepTitle
import com.saytype.android.design.OtSection
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MIT_FILE = "opentypeless-desktop-MIT.txt"
private const val APACHE_FILE = "apache-2.0.txt"

private class Component(val name: String, @param:StringRes val note: Int, val file: String)

private val COMPONENTS = listOf(
    Component("OpenTypeless desktop", R.string.app_license_prompts, MIT_FILE),
    Component("AndroidX, Jetpack Compose, Room", R.string.app_license_apache, APACHE_FILE),
    Component("Kotlin, kotlinx", R.string.app_license_apache, APACHE_FILE),
    Component("OkHttp, Okio", R.string.app_license_apache, APACHE_FILE),
)

@Composable
fun AboutPage(open: (Page) -> Unit, onBack: () -> Unit) {
    PushedPage(stringResource(R.string.app_about), onBack) {
        StepTitle(stringResource(R.string.app_name), stringResource(R.string.app_about_body))
        OtSection {
            SettingRow(stringResource(R.string.app_version), null, icon = AppIcons.Info, value = BuildConfig.VERSION_NAME)
        }
        OtSection(title = stringResource(R.string.app_licenses)) {
            COMPONENTS.forEachIndexed { index, component ->
                if (index > 0) RowDivider()
                SettingRow(
                    component.name,
                    { open(Page.License(component.file)) },
                    icon = AppIcons.Document,
                    subtitle = stringResource(component.note),
                )
            }
        }
    }
}

@Composable
fun LicensePage(file: String, onBack: () -> Unit) {
    val assets = LocalContext.current.assets
    val paragraphs by produceState(emptyList<String>(), file) {
        value = withContext(Dispatchers.IO) { assets.open(file).bufferedReader().readText() }
            .split(Regex("\\n\\s*\\n"))
            .map { paragraph -> paragraph.lines().joinToString(" ") { it.trim() }.trim() }
            .filter { it.isNotEmpty() }
    }
    PushedPage(stringResource(if (file == MIT_FILE) R.string.app_license_mit_title else R.string.app_license_apache_title), onBack) {
        Column(verticalArrangement = Arrangement.spacedBy(OtSpacing.md)) {
            paragraphs.forEach { Text(it, style = OtTheme.type.footnote, color = OtTheme.colors.textSecondary) }
        }
    }
}
