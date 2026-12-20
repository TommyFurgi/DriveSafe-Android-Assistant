package com.example.drivesafeassistant.services

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.example.drivesafeassistant.utils.DetectedSpeechLang
import com.example.drivesafeassistant.utils.DrivePrefs
import com.example.drivesafeassistant.utils.DriveSafeLog
import com.example.drivesafeassistant.utils.LanguageDetector
import com.example.drivesafeassistant.utils.Speech

class NotificationReaderService : NotificationListenerService() {

    /** key → last spoken content fingerprint (avoids re-reading Spotify/media updates). */
    private val spokenByKey = LinkedHashMap<String, String>(64, 0.75f, true)

    override fun onListenerConnected() {
        super.onListenerConnected()
        isConnected = true
        DriveSafeLog.call("NotificationReader.onListenerConnected", "driveMode=${Speech.isDriveModeOn(this)}")
        if (Speech.isDriveModeOn(this)) DriveModeSpeechService.start(this)
    }

    override fun onListenerDisconnected() {
        isConnected = false
        DriveSafeLog.call("NotificationReader.onListenerDisconnected")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            requestRebind(ComponentName(this, NotificationReaderService::class.java))
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        synchronized(spokenByKey) {
            spokenByKey.remove(sbn.key)
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        DriveSafeLog.call(
            "NotificationReader.onNotificationPosted",
            "pkg=${sbn.packageName} id=${sbn.id} key=${sbn.key}"
        )

        if (!Speech.isDriveModeOn(this)) return
        DriveModeSpeechService.ensureRunning(this)
        if (sbn.packageName == packageName) return
        if (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (isMediaOrTransport(sbn)) {
            DriveSafeLog.call("NotificationReader.skipMedia", "pkg=${sbn.packageName}")
            return
        }

        val since = Speech.driveModeSince(this)
        if (since > 0L && sbn.postTime + 2_000L < since) return

        val spoken = spokenText(sbn) ?: return
        if (!markIfNew(sbn.key, spoken.text)) {
            DriveSafeLog.call("NotificationReader.skipDuplicate", "key=${sbn.key}")
            return
        }

        DriveSafeLog.call("NotificationReader.forward", "lang=${spoken.language} text=${spoken.text}")
        DriveModeSpeechService.speak(this, spoken.text, spoken.language)
    }

    private fun isMediaOrTransport(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification
        if (n.category == Notification.CATEGORY_TRANSPORT) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            val template = n.extras.getString(Notification.EXTRA_TEMPLATE).orEmpty()
            if (template.contains("MediaStyle", ignoreCase = true)) return true
        }
        return false
    }

    private fun markIfNew(key: String, content: String): Boolean {
        synchronized(spokenByKey) {
            if (spokenByKey[key] == content) return false
            spokenByKey[key] = content
            while (spokenByKey.size > MAX_SPOKEN_KEYS) {
                val oldest = spokenByKey.entries.iterator()
                if (!oldest.hasNext()) break
                oldest.next()
                oldest.remove()
            }
            return true
        }
    }

    private fun spokenText(sbn: StatusBarNotification): SpokenNotification? {
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val body = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
            .ifEmpty { extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty() }
        if (title.isEmpty() && body.isEmpty()) return null

        val app = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        }.getOrDefault(sbn.packageName)

        val content = buildString {
            if (title.isNotEmpty()) append(title)
            if (body.isNotEmpty() && body != title) {
                if (isNotEmpty()) append(". ")
                append(body)
            }
        }
        val language = LanguageDetector.resolve(
            DrivePrefs.ttsLanguagePreference(this),
            content.ifBlank { app }
        )
        val prefix = when (language) {
            DetectedSpeechLang.POLISH -> "Powiadomienie z $app"
            DetectedSpeechLang.ENGLISH -> "Notification from $app"
        }
        val text = if (content.isEmpty()) prefix else "$prefix. $content"
        return SpokenNotification(text, language)
    }

    private data class SpokenNotification(
        val text: String,
        val language: DetectedSpeechLang
    )

    companion object {
        private const val REBIND_RETRY_MS = 2_000L
        private const val MAX_SPOKEN_KEYS = 100

        @Volatile
        var isConnected: Boolean = false
            private set

        @Volatile
        private var bindInFlight = false

        fun hasAccess(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

        fun ensureBound(context: Context) {
            val app = context.applicationContext
            val component = ComponentName(app, NotificationReaderService::class.java)
            val access = hasAccess(app)
            DriveSafeLog.call("NotificationReader.ensureBound", "access=$access connected=$isConnected")

            if (!access || isConnected) return
            if (bindInFlight) {
                DriveSafeLog.call("NotificationReader.ensureBound", "bind already in flight")
                return
            }

            bindInFlight = true
            DriveSafeLog.call("NotificationReader.requestRebind")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                requestRebind(component)
            }

            Handler(Looper.getMainLooper()).postDelayed({
                if (isConnected) {
                    bindInFlight = false
                    DriveSafeLog.call("NotificationReader.ensureBound", "rebind succeeded")
                    return@postDelayed
                }
                DriveSafeLog.call("NotificationReader.requestRebind", "retry")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    requestRebind(component)
                }
                Handler(Looper.getMainLooper()).postDelayed({
                    bindInFlight = false
                    if (isConnected) {
                        DriveSafeLog.call("NotificationReader.ensureBound", "rebind succeeded on retry")
                        return@postDelayed
                    }
                    DriveSafeLog.call("NotificationReader.softToggleComponent", "rebind failed, forcing reset")
                    softToggleComponent(app, component)
                }, REBIND_RETRY_MS)
            }, REBIND_RETRY_MS)
        }

        private fun softToggleComponent(context: Context, component: ComponentName) {
            try {
                val pm = context.packageManager
                pm.setComponentEnabledSetting(
                    component,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
                pm.setComponentEnabledSetting(
                    component,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    requestRebind(component)
                }
                DriveSafeLog.call("NotificationReader.softToggleComponent", "done")
            } catch (error: Exception) {
                DriveSafeLog.call("NotificationReader.softToggleComponent", "failed: ${error.message}")
            }
        }
    }
}
