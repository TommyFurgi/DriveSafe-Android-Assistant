package com.example.drivesafeassistant.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.example.drivesafeassistant.MainActivity
import com.example.drivesafeassistant.R
import com.example.drivesafeassistant.utils.DetectedSpeechLang
import com.example.drivesafeassistant.utils.DriveSafeLog
import com.example.drivesafeassistant.utils.Speech

class DriveModeSpeechService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var mediaSession: MediaSession? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val keepAlive = object : Runnable {
        override fun run() {
            if (!Speech.isDriveModeOn(this@DriveModeSpeechService)) return
            DriveSafeLog.call("DriveModeSpeech.keepAlive")
            promoteToForeground(playing = true)
            NotificationReaderService.ensureBound(this@DriveModeSpeechService)
            Speech.ensure(this@DriveModeSpeechService)
            handler.postDelayed(this, KEEP_ALIVE_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        DriveSafeLog.call("DriveModeSpeech.onCreate")
        createChannel()
        startMediaSession()
        Speech.ensure(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        DriveSafeLog.call("DriveModeSpeech.onStartCommand", "action=${intent?.action ?: "START"}")
        when (intent?.action) {
            ACTION_STOP -> {
                Speech.setDriveMode(this, false)
                stopKeepAlive()
                releaseWakeLock()
                releaseMediaSession()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_SPEAK -> {
                promoteToForeground(playing = true)
                acquireWakeLock()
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
                promoteToForeground(playing = true)
                if (!Speech.isDriveModeOn(this)) Speech.setDriveMode(this, true)
                Speech.ensure(this)
                NotificationReaderService.ensureBound(this)
            }
        }
        startKeepAlive()
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        DriveSafeLog.call("DriveModeSpeech.onTaskRemoved")
        if (Speech.isDriveModeOn(this)) {
            promoteToForeground(playing = true)
            NotificationReaderService.ensureBound(this)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        stopKeepAlive()
        releaseWakeLock()
        releaseMediaSession()
        super.onDestroy()
    }

    private fun promoteToForeground(playing: Boolean) {
        DriveSafeLog.call("DriveModeSpeech.promoteToForeground", "playing=$playing")
        updatePlaybackState(playing)
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startMediaSession() {
        if (mediaSession != null) return
        mediaSession = MediaSession(this, "DriveSafeTTS").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onStop() {
                    Speech.stop()
                }

                override fun onPause() {
                    Speech.stop()
                }
            })
            setMetadata(
                MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, getString(R.string.drive_mode_notification_title))
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, getString(R.string.app_name))
                    .build()
            )
            setPlaybackState(playbackState(playing = true))
            isActive = true
        }
    }

    private fun updatePlaybackState(playing: Boolean) {
        mediaSession?.setPlaybackState(playbackState(playing))
        mediaSession?.isActive = true
    }

    private fun playbackState(playing: Boolean): PlaybackState {
        val state = if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        return PlaybackState.Builder()
            .setActions(
                PlaybackState.ACTION_PLAY or
                    PlaybackState.ACTION_PAUSE or
                    PlaybackState.ACTION_STOP or
                    PlaybackState.ACTION_PLAY_PAUSE
            )
            .setState(state, PlaybackState.PLAYBACK_POSITION_UNKNOWN, if (playing) 1f else 0f)
            .build()
    }

    private fun releaseMediaSession() {
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
    }

    private fun startKeepAlive() {
        handler.removeCallbacks(keepAlive)
        handler.postDelayed(keepAlive, KEEP_ALIVE_MS)
    }

    private fun stopKeepAlive() {
        handler.removeCallbacks(keepAlive)
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(PowerManager::class.java) ?: return
        if (wakeLock == null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DriveSafe:tts").apply {
                setReferenceCounted(false)
            }
        }
        runCatching { wakeLock?.acquire(60_000L) }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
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
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val mediaStyle = Notification.MediaStyle().setShowActionsInCompactView(0)
        mediaSession?.sessionToken?.let { mediaStyle.setMediaSession(it) }
        return builder
            .setContentTitle(getString(R.string.drive_mode_notification_title))
            .setContentText(getString(R.string.drive_mode_notification_text))
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setStyle(mediaStyle)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                    getString(R.string.drive_mode_stop),
                    stop
                ).build()
            )
            .build()
            .also {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    it.extras.putInt(
                        "android.foregroundServiceBehavior",
                        Notification.FOREGROUND_SERVICE_IMMEDIATE
                    )
                }
            }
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
        private const val KEEP_ALIVE_MS = 4 * 60_000L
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
