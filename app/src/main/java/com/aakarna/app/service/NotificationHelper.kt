package com.aakarna.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.aakarna.app.MainActivity
import com.aakarna.app.R
import com.aakarna.app.audio.AudioCaptureService
import com.aakarna.app.audio.buffer.AudioEngineMode
import com.aakarna.app.audio.buffer.RollingBufferState

/**
 * Builds and updates rich, interactive media/foreground notifications for Aakarna.
 */
class NotificationHelper(private val context: Context) {

    companion object {
        const val CHANNEL_ID = "aakarna_audio_sentry_channel"
        const val NOTIFICATION_ID = 1001

        const val ACTION_SAVE_BUFFER = "com.aakarna.app.ACTION_SAVE_BUFFER"
        const val ACTION_SWITCH_MODE = "com.aakarna.app.ACTION_SWITCH_MODE"
        const val ACTION_STOP_SERVICE = "com.aakarna.app.ACTION_STOP_SERVICE"
        const val ACTION_PAUSE_RESUME = "com.aakarna.app.ACTION_PAUSE_RESUME"
    }

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notification_channel_desc)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    fun buildNotification(state: RollingBufferState): Notification {
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            context,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Action: Save Buffer (only shown if Retrospective Mode or to save snapshot)
        val saveIntent = Intent(context, AudioCaptureService::class.java).apply {
            action = ACTION_SAVE_BUFFER
        }
        val savePendingIntent = PendingIntent.getService(
            context,
            1,
            saveIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Action: Switch Mode
        val switchModeIntent = Intent(context, AudioCaptureService::class.java).apply {
            action = ACTION_SWITCH_MODE
        }
        val switchModePendingIntent = PendingIntent.getService(
            context,
            2,
            switchModeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Action: Stop
        val stopIntent = Intent(context, AudioCaptureService::class.java).apply {
            action = ACTION_STOP_SERVICE
        }
        val stopPendingIntent = PendingIntent.getService(
            context,
            3,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (state.mode == AudioEngineMode.RETROSPECTIVE) {
            "ఆకర్ణ • Rolling Sentry (${state.maxDurationFormatted})"
        } else {
            "ఆకర్ణ • Continuous Recording"
        }

        val contentText = if (state.mode == AudioEngineMode.RETROSPECTIVE) {
            "Buffered ${state.currentDurationFormatted} • ${state.usedMemoryFormatted} RAM"
        } else {
            "Recorded ${state.currentDurationFormatted} • Streaming to file"
        }

        val saveActionTitle = "Save Last ${state.maxDurationFormatted}"
        val switchActionTitle = if (state.mode == AudioEngineMode.RETROSPECTIVE) {
            "Switch to Continuous"
        } else {
            "Switch to Rolling"
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_mic)
            .setContentTitle(title)
            .setContentText(contentText)
            .setSubText(if (state.isPaused) "Paused (Call/Focus)" else "Active Sentry")
            .setContentIntent(openAppPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        // Add Action 1: Save Buffer
        if (state.mode == AudioEngineMode.RETROSPECTIVE) {
            builder.addAction(
                android.R.drawable.ic_menu_save,
                saveActionTitle,
                savePendingIntent
            )
        }

        // Add Action 2: Switch Mode
        builder.addAction(
            android.R.drawable.ic_menu_rotate,
            switchActionTitle,
            switchModePendingIntent
        )

        // Add Action 3: Stop
        builder.addAction(
            android.R.drawable.ic_menu_close_clear_cancel,
            "Stop",
            stopPendingIntent
        )

        return builder.build()
    }

    fun updateNotification(state: RollingBufferState) {
        if (state.isCapturing) {
            notificationManager.notify(NOTIFICATION_ID, buildNotification(state))
        }
    }
}
