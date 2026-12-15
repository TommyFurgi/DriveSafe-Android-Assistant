package com.example.drivesafeassistant.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.drivesafeassistant.MainActivity
import com.example.drivesafeassistant.R
import com.example.drivesafeassistant.utils.DetectedSpeechLang
import com.example.drivesafeassistant.utils.DriveSafeLog
import com.example.drivesafeassistant.utils.Speech

class DriveModeSpeechService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        DriveSafeLog.call("DriveModeSpeech.onCreate")
        createChannel()
        Speech.ensure(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        DriveSafeLog.call("DriveModeSpeech.onStartCommand", "action=${intent?.action ?: "START"}")
        when (intent?.action) {
            ACTION_STOP -> {
                Speech.setDriveMode(this, false)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_SPEAK -> {
                promoteToForeground()
                val text = intent.getStringExtra(EXTRA_TEXT).orEmpty()
                val language = intent.getStringExtra(EXTRA_LANG)
                    ?.let { raw -> DetectedSpeechLang.entries.firstOrNull { it.name == raw } }
                Speech.ensure(this) {
                    if (text.isNotEmpty() && Speech.isDriveModeOn(this@DriveModeSpeechService)) {
                        Speech.speak(text, queue = true, language = language)
                    }
                }
            }
            else -> {
                promoteToForeground()
                if (!Speech.isDriveModeOn(this)) Speech.setDriveMode(this, true)
                Speech.ensure(this)
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        DriveSafeLog.call("DriveModeSpeech.onTaskRemoved")
        if (Speech.isDriveModeOn(this)) promoteToForeground()
        super.onTaskRemoved(rootIntent)
    }

    private fun promoteToForeground() {
        DriveSafeLog.call("DriveModeSpeech.promoteToForeground")
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, DriveModeSpeechService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.drive_mode_notification_title))
            .setContentText(getString(R.string.drive_mode_notification_text))
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .addAction(0, getString(R.string.drive_mode_stop), stop)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.drive_mode_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.drive_mode_channel_description)
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "drive_mode_speech"
        private const val NOTIFICATION_ID = 1001
        private const val EXTRA_TEXT = "extra_text"
        private const val EXTRA_LANG = "extra_lang"
        const val ACTION_STOP = "com.example.drivesafeassistant.action.STOP_DRIVE_MODE"
        const val ACTION_SPEAK = "com.example.drivesafeassistant.action.SPEAK"

        fun start(context: Context) {
            ensureRunning(context)
        }

        fun ensureRunning(context: Context) {
            DriveSafeLog.call("DriveModeSpeech.ensureRunning")
            runCatching {
                ContextCompat.startForegroundService(
                    context.applicationContext,
                    Intent(context.applicationContext, DriveModeSpeechService::class.java)
                )
            }.onFailure {
                DriveSafeLog.call("DriveModeSpeech.ensureRunning", "failed: ${it.message}")
            }
        }

        fun speak(context: Context, text: String, language: DetectedSpeechLang? = null) {
            DriveSafeLog.call("DriveModeSpeech.speak", "lang=$language text=$text")
            if (text.isBlank()) return
            val app = context.applicationContext
            runCatching {
                ContextCompat.startForegroundService(
                    app,
                    Intent(app, DriveModeSpeechService::class.java)
                        .setAction(ACTION_SPEAK)
                        .putExtra(EXTRA_TEXT, text)
                        .putExtra(EXTRA_LANG, language?.name)
                )
            }.onFailure {
                DriveSafeLog.call("DriveModeSpeech.speak", "failed: ${it.message}")
                Speech.ensure(app) {
                    Speech.speak(text, queue = true, language = language)
                }
            }
        }

        fun stop(context: Context) {
            DriveSafeLog.call("DriveModeSpeech.stop")
            runCatching {
                context.startService(Intent(context, DriveModeSpeechService::class.java).setAction(ACTION_STOP))
            }
        }
    }
}
