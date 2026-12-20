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
        DrivePrefs.setPendingBluetooth(app, null, null)
        DriveSafeLog.call("DriveModePromptNotifier.show", reason)

        val cycling = reason.contains("bicycle", ignoreCase = true) ||
            reason.contains("cycling", ignoreCase = true)
        val body = app.getString(
            if (cycling) R.string.drive_prompt_cycling_text else R.string.drive_prompt_text
        )
        val title = app.getString(
            if (cycling) R.string.drive_prompt_cycling_title else R.string.drive_prompt_title
        )
        val notification = baseBuilder(app)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .addAction(0, app.getString(R.string.drive_prompt_enable), action(app, 1, DriveModePromptReceiver.ACTION_ENABLE))
            .addAction(0, app.getString(R.string.drive_prompt_decline), action(app, 2, DriveModePromptReceiver.ACTION_DECLINE))
            .build()

        app.getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, notification)
    }

    fun showForBluetooth(context: Context, address: String, deviceName: String) {
        val app = context.applicationContext
        createChannel(app)
        DrivePrefs.setPromptPending(app, true)
        DrivePrefs.setPendingBluetooth(app, address, deviceName)
        DriveSafeLog.call("DriveModePromptNotifier.showForBluetooth", "name=$deviceName addr=$address")

        val body = app.getString(R.string.drive_prompt_bt_text, deviceName)
        val notification = baseBuilder(app)
            .setContentTitle(app.getString(R.string.drive_prompt_bt_title))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .addAction(
                0,
                app.getString(R.string.drive_prompt_always),
                action(app, 11, DriveModePromptReceiver.ACTION_BT_ALWAYS, address, deviceName)
            )
            .addAction(
                0,
                app.getString(R.string.drive_prompt_enable),
                action(app, 12, DriveModePromptReceiver.ACTION_BT_ENABLE_ONCE, address, deviceName)
            )
            .addAction(
                0,
                app.getString(R.string.drive_prompt_never),
                action(app, 13, DriveModePromptReceiver.ACTION_BT_NEVER, address, deviceName)
            )
            .build()

        app.getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, notification)
    }

    fun dismiss(context: Context) {
        val app = context.applicationContext
        DrivePrefs.setPromptPending(app, false)
        DrivePrefs.setPendingBluetooth(app, null, null)
        app.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        DriveSafeLog.call("DriveModePromptNotifier.dismiss")
    }

    private fun baseBuilder(app: Context): NotificationCompat.Builder {
        val openApp = PendingIntent.getActivity(
            app, 0, Intent(app, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(openApp)
            .setAutoCancel(false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
    }

    private fun action(
        app: Context,
        requestCode: Int,
        action: String,
        address: String? = null,
        name: String? = null
    ): PendingIntent {
        val intent = Intent(app, DriveModePromptReceiver::class.java).setAction(action)
        if (address != null) {
            intent.putExtra(DriveModePromptReceiver.EXTRA_ADDRESS, address)
            intent.putExtra(DriveModePromptReceiver.EXTRA_NAME, name)
        }
        return PendingIntent.getBroadcast(
            app,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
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
