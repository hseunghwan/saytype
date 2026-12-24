package com.saytype.android.core.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.saytype.android.R
import com.saytype.android.core
import com.saytype.android.core.session.SessionState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class RecordingService : Service() {
    private var untilRecordingEnds: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.recording_channel_name), NotificationManager.IMPORTANCE_LOW).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE)
        }
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.recording_notification_title))
            .setWhen(intent?.getLongExtra(EXTRA_STARTED_AT, 0L)?.takeIf { it > 0 } ?: System.currentTimeMillis())
            .setUsesChronometer(true)
            .setShowWhen(true)
            .setOngoing(true)
            .setContentIntent(open)
            .build()
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        _inForeground.value = true
        untilRecordingEnds = untilRecordingEnds ?: core.scope.launch {
            core.controller.state.first { it !is SessionState.Recording }
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        _inForeground.value = false
        untilRecordingEnds?.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "recording"
        private const val NOTIFICATION_ID = 20_001
        private const val EXTRA_STARTED_AT = "startedAt"

        private val _inForeground = MutableStateFlow(false)
        val inForeground: StateFlow<Boolean> = _inForeground.asStateFlow()

        fun start(context: Context, startedAtWallClock: Long) {
            context.startForegroundService(
                Intent(context, RecordingService::class.java).putExtra(EXTRA_STARTED_AT, startedAtWallClock),
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, RecordingService::class.java))
        }
    }
}
