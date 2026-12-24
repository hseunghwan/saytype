package com.saytype.android.app.home

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.saytype.android.R
import com.saytype.android.app.ui.AppIcons
import com.saytype.android.app.ui.AppSheet
import com.saytype.android.app.ui.Copy
import com.saytype.android.app.ui.NumberedSteps
import com.saytype.android.app.ui.Scene
import com.saytype.android.app.ui.SceneIllustration
import com.saytype.android.app.ui.string
import com.saytype.android.design.OtPillButton
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtTheme
import com.saytype.android.design.PillStyle

enum class Topic(
    val icon: ImageVector,
    val scene: Scene,
    @param:StringRes val title: Int,
    @param:StringRes val summary: Int,
    val steps: List<Copy>,
) {
    Dictate(
        AppIcons.Mic,
        Scene.Dictate,
        R.string.app_topic_dictate,
        R.string.app_topic_dictate_summary,
        listOf(Copy(R.string.app_topic_dictate_1, R.string.keyboard_talk), Copy(R.string.app_topic_dictate_2), Copy(R.string.app_topic_dictate_3)),
    ),
    Translate(
        AppIcons.Translate,
        Scene.Translate,
        R.string.app_topic_translate,
        R.string.app_topic_translate_summary,
        listOf(Copy(R.string.app_topic_translate_1), Copy(R.string.app_topic_translate_2, R.string.keyboard_talk), Copy(R.string.app_topic_translate_3)),
    ),
    Edit(
        AppIcons.Edit,
        Scene.Edit,
        R.string.app_topic_edit,
        R.string.app_topic_edit_summary,
        listOf(Copy(R.string.app_topic_edit_1), Copy(R.string.app_topic_edit_2, R.string.keyboard_edit), Copy(R.string.app_topic_edit_3)),
    ),
    Compose(
        AppIcons.Compose,
        Scene.Compose,
        R.string.app_topic_compose,
        R.string.app_topic_compose_summary,
        listOf(Copy(R.string.app_topic_compose_1, R.string.keyboard_write), Copy(R.string.app_topic_compose_2), Copy(R.string.app_topic_compose_3)),
    ),
    Bubble(
        AppIcons.Bubble,
        Scene.BubbleUse,
        R.string.app_topic_bubble,
        R.string.app_topic_bubble_summary,
        listOf(Copy(R.string.app_topic_bubble_1), Copy(R.string.app_topic_bubble_2), Copy(R.string.app_topic_bubble_3)),
    ),
}

@Composable
fun TopicSheet(topic: Topic, onDismiss: () -> Unit) {
    AppSheet(onDismiss, stringResource(topic.title)) {
        Column(Modifier.padding(horizontal = OtSpacing.page), verticalArrangement = Arrangement.spacedBy(OtSpacing.lg)) {
            Text(stringResource(topic.summary), style = OtTheme.type.body, color = OtTheme.colors.textSecondary)
            SceneIllustration(topic.scene)
            NumberedSteps(topic.steps.map { it.string() })
            OtPillButton(stringResource(R.string.app_close), onDismiss, Modifier.fillMaxWidth(), style = PillStyle.Secondary)
        }
    }
}
