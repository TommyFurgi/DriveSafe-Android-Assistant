package com.example.drivesafeassistant.detection

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.drivesafeassistant.MainActivity
import com.example.drivesafeassistant.R
import com.example.drivesafeassistant.utils.DrivePrefs
import com.example.drivesafeassistant.utils.DriveSafeLog

object DriveModePromptNotifier {
    private const val CHANNEL_ID = "drive_mode_prompt"
    const val NOTIFICATION_ID = 1002

    fun show(context: Context, reason: String) {
        val app = context.applicationContext
        createChannel(app)
        DrivePrefs.setPromptPending(app, true)
        DriveSafeLog.call("DriveModePromptNotifier.show", reason)

        val openApp = PendingIntent.getActivity(
            app, 0, Intent(app, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val enable = PendingIntent.getBroadcast(
            app, 1,
            Intent(app, DriveModePromptReceiver::class.java)
                .setAction(DriveModePromptReceiver.ACTION_ENABLE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val decline = PendingIntent.getBroadcast(
            app, 2,
            Intent(app, DriveModePromptReceiver::class.java)
                .setAction(DriveModePromptReceiver.ACTION_DECLINE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(app.getString(R.string.drive_prompt_title))
            .setContentText(app.getString(R.string.drive_prompt_text))
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(app.getString(R.string.drive_prompt_text))
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(openApp)
            .setAutoCancel(false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, app.getString(R.string.drive_prompt_enable), enable)
            .addAction(0, app.getString(R.string.drive_prompt_decline), decline)
            .build()

        app.getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, notification)
    }

    fun dismiss(context: Context) {
        val app = context.applicationContext
        DrivePrefs.setPromptPending(app, false)
        app.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        DriveSafeLog.call("DriveModePromptNotifier.dismiss")
    }

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.drive_prompt_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.drive_prompt_channel_description)
            setShowBadge(true)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
}
