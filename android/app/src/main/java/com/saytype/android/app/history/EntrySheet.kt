package com.saytype.android.app.history

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.saytype.android.R
import com.saytype.android.app.AppServices
import com.saytype.android.app.LocalServices
import com.saytype.android.app.LocalSettings
import com.saytype.android.app.ui.AppDialog
import com.saytype.android.app.ui.AppIcons
import com.saytype.android.app.ui.AppSheet
import com.saytype.android.app.ui.IconAction
import com.saytype.android.app.ui.LanguageNames
import com.saytype.android.app.ui.LocalToasts
import com.saytype.android.app.ui.SettingRow
import com.saytype.android.app.ui.Tag
import com.saytype.android.app.ui.clockText
import com.saytype.android.app.ui.dayOf
import com.saytype.android.app.ui.dayText
import com.saytype.android.app.ui.timeText
import com.saytype.android.core.session.ErrorKind
import com.saytype.android.core.session.VoiceMode
import com.saytype.android.core.storage.HistoryEntry
import com.saytype.android.design.OtRadius
import com.saytype.android.design.OtSpacing
import com.saytype.android.design.OtTheme
import com.saytype.android.design.OtToastState
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class HistoryActions(
    private val context: Context,
    private val view: View,
    private val scope: CoroutineScope,
    private val clipboard: Clipboard,
    private val services: AppServices,
    private val toasts: OtToastState,
    private val haptics: Boolean,
) {
    fun copy(entry: HistoryEntry) {
        tick()
        scope.launch {
            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("SayType", entry.text)))
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) toasts.show(context.getString(R.string.app_copied))
        }
    }

    fun shareText(entry: HistoryEntry) = share(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, entry.text))

    fun shareAudio(path: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", File(path))
        val intent = Intent(Intent.ACTION_SEND)
            .setType("audio/wav")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = ClipData.newRawUri(null, uri)
        share(intent)
    }

    fun retry(entry: HistoryEntry) = services.retrier.retry(entry) { error ->
        toasts.show(context.getString(if (error == null) R.string.app_retry_done else error.message()))
    }

    fun delete(entry: HistoryEntry) {
        tick()
        services.core.scope.launch { services.core.history.delete(entry) }
    }

    private fun share(intent: Intent) = context.startActivity(Intent.createChooser(intent, null))

    private fun tick() {
        if (haptics) view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
    }

    private fun ErrorKind.message(): Int = when (this) {
        ErrorKind.AudioFailed -> R.string.app_retry_no_audio
        ErrorKind.Network -> R.string.error_network
        ErrorKind.Auth -> R.string.error_auth
        ErrorKind.Timeout -> R.string.error_timeout
        ErrorKind.Silent -> R.string.error_silent
        ErrorKind.Permission, ErrorKind.RecordingLimit, ErrorKind.Unknown -> R.string.error_unknown
    }
}

@Composable
fun rememberHistoryActions(): HistoryActions {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val services = LocalServices.current
    val toasts = LocalToasts.current
    val haptics = LocalSettings.current.haptics
    return remember(context, view, haptics) { HistoryActions(context, view, scope, clipboard, services, toasts, haptics) }
}

@Composable
fun VoiceMode.label(): String = when (this) {
    VoiceMode.Dictation -> stringResource(R.string.app_mode_dictation)
    is VoiceMode.Translation -> stringResource(R.string.app_mode_translation, LanguageNames.of(target, LocalConfiguration.current.locales[0]))
    is VoiceMode.Rewrite -> stringResource(R.string.app_mode_rewrite)
    VoiceMode.HelpMeWrite -> stringResource(R.string.app_mode_compose)
}

fun VoiceMode.icon(): ImageVector = when (this) {
    VoiceMode.Dictation -> AppIcons.Mic
    is VoiceMode.Translation -> AppIcons.Translate
    is VoiceMode.Rewrite -> AppIcons.Edit
    VoiceMode.HelpMeWrite -> AppIcons.Compose
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EntrySheet(entry: HistoryEntry, retrying: Boolean, actions: HistoryActions, onDismiss: () -> Unit) {
    val colors = OtTheme.colors
    val audio = remember(entry.audioPath) { entry.audioPath?.takeIf { File(it).exists() } }
    val look = entry.look()
    var confirming by rememberSaveable { mutableStateOf(false) }
    AppSheet(onDismiss) {
        Column(Modifier.padding(horizontal = OtSpacing.page), verticalArrangement = Arrangement.spacedBy(OtSpacing.lg)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(OtSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(OtSpacing.xs),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Tag(entry.mode.label(), icon = entry.mode.icon())
                val app = rememberAppName(entry.appPackage)
                Text(
                    listOfNotNull(dayText(dayOf(entry.createdAt)), timeText(entry.createdAt), app).joinToString(" · "),
                    style = OtTheme.type.footnote,
                    color = colors.textTertiary,
                )
            }
            if (look == null) {
                SelectionContainer { Text(entry.text, style = OtTheme.type.bodyLarge, color = colors.textPrimary) }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(OtSpacing.xs)) {
                    Text(stringResource(look.label), style = OtTheme.type.headline, color = colors.textPrimary)
                    Text(
                        stringResource(if (audio == null) R.string.app_entry_no_audio else look.body),
                        style = OtTheme.type.body,
                        color = colors.textSecondary,
                    )
                }
            }
            if (entry.rawText.isNotBlank() && entry.refinedText.isNotBlank() && entry.rawText != entry.refinedText) RawText(entry.rawText)
            if (audio != null) AudioRow(audio)
        }
        Column(Modifier.padding(horizontal = OtSpacing.xs).padding(top = OtSpacing.md)) {
            if (look == null) {
                SettingRow(stringResource(R.string.app_copy), { actions.copy(entry) }, icon = AppIcons.Copy, trailing = {})
                SettingRow(stringResource(R.string.app_share_text), { actions.shareText(entry) }, icon = AppIcons.Share, trailing = {})
            }
            if (audio != null) {
                SettingRow(stringResource(R.string.app_share_audio), { actions.shareAudio(audio) }, icon = AppIcons.AudioFile, trailing = {})
                if (entry.canRetry) {
                    SettingRow(
                        stringResource(if (retrying) R.string.app_retrying else R.string.app_retry),
                        { actions.retry(entry) }.takeIf { !retrying },
                        icon = AppIcons.Retry,
                        trailing = {},
                    )
                }
            }
            SettingRow(stringResource(R.string.app_delete), { confirming = true }, icon = AppIcons.Delete, titleColor = colors.error, trailing = {})
        }
    }
    if (confirming) {
        AppDialog(
            title = stringResource(R.string.app_entry_delete_title),
            body = stringResource(R.string.app_entry_delete_body),
            confirm = stringResource(R.string.app_delete),
            onConfirm = {
                confirming = false
                onDismiss()
                actions.delete(entry)
            },
            onDismiss = { confirming = false },
            destructive = true,
        )
    }
}

@Composable
private fun RawText(text: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(OtRadius.md))
            .background(OtTheme.colors.fillThin)
            .padding(OtSpacing.md),
        verticalArrangement = Arrangement.spacedBy(OtSpacing.xs),
    ) {
        Text(stringResource(R.string.app_entry_raw), style = OtTheme.type.caption, color = OtTheme.colors.textTertiary)
        SelectionContainer { Text(text, style = OtTheme.type.footnote, color = OtTheme.colors.textSecondary) }
    }
}

@Composable
fun rememberAppName(packageName: String?): String? {
    val packages = LocalContext.current.packageManager
    return remember(packageName) {
        try {
            packageName?.let { packages.getApplicationLabel(packages.getApplicationInfo(it, 0)).toString() }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }
}

@Stable
private class Playback(path: String) {
    private val player = MediaPlayer()
    var durationMs by mutableIntStateOf(0)
        private set
    var positionMs by mutableIntStateOf(0)
        private set
    var playing by mutableStateOf(false)
        private set

    init {
        try {
            player.setDataSource(path)
            player.prepare()
            durationMs = player.duration
            player.setOnCompletionListener {
                playing = false
                positionMs = 0
            }
        } catch (_: IOException) {
            durationMs = 0
        }
    }

    fun toggle() {
        if (playing) player.pause() else player.start()
        playing = !playing
    }

    fun sample() {
        positionMs = player.currentPosition
    }

    fun release() = player.release()
}

@Composable
private fun AudioRow(path: String) {
    val playback = remember(path) { Playback(path) }
    DisposableEffect(playback) { onDispose(playback::release) }
    LaunchedEffect(playback, playback.playing) {
        while (playback.playing) {
            playback.sample()
            delay(80)
        }
    }
    if (playback.durationMs == 0) return
    val colors = OtTheme.colors
    val progress = playback.positionMs.toFloat() / playback.durationMs
    Row(
        Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(colors.fillThin)
            .padding(start = OtSpacing.xs, end = OtSpacing.xl),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OtSpacing.sm),
    ) {
        IconAction(
            if (playback.playing) AppIcons.Pause else AppIcons.Play,
            stringResource(if (playback.playing) R.string.app_pause_audio else R.string.app_play_audio),
            playback::toggle,
            tint = colors.textPrimary,
        )
        Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(colors.fillSelected)) {
            Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(4.dp).clip(CircleShape).background(if (playback.playing) colors.accent else colors.textPrimary))
        }
        Text(
            clockText((if (playback.positionMs == 0) playback.durationMs else playback.positionMs).toLong()),
            style = OtTheme.type.footnote,
            color = colors.textSecondary,
        )
    }
}
