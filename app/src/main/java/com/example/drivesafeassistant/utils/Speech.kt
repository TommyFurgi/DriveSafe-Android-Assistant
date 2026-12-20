package com.example.drivesafeassistant.utils

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

object Speech : TextToSpeech.OnInitListener {
    private const val PREFS = "drive_safe_prefs"
    private const val KEY_DRIVE_MODE = "drive_mode_active"
    private const val KEY_DRIVE_MODE_SINCE = "drive_mode_since"
    private const val INIT_TIMEOUT_MS = 8_000L

    private val polishLocale = Locale.forLanguageTag("pl-PL")
    private val englishLocale = Locale.US
    private val mainHandler = Handler(Looper.getMainLooper())

    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val pending = ArrayDeque<PendingUtterance>()
    private lateinit var appContext: Context
    private lateinit var audio: AudioManager
    private var tts: TextToSpeech? = null
    private var focus: AudioFocusRequest? = null
    private val readyCallbacks = ArrayDeque<() -> Unit>()
    private var activeLocale: Locale? = null
    private var initializing = false
    private var retryAfterRecreate: PendingUtterance? = null
    private var focusGranted = false
    private var wakeLock: PowerManager.WakeLock? = null

    @Volatile var isReady = false
        private set

    @Volatile var isEnglishAvailable = false
        private set

    @Volatile var isPolishAvailable = false
        private set

    fun isDriveModeOn(context: Context) =
        prefs(context).getBoolean(KEY_DRIVE_MODE, false)

    fun driveModeSince(context: Context) =
        prefs(context).getLong(KEY_DRIVE_MODE_SINCE, 0L)

    fun setDriveMode(context: Context, active: Boolean) {
        DriveSafeLog.call("Speech.setDriveMode", "active=$active")
        prefs(context).edit()
            .putBoolean(KEY_DRIVE_MODE, active)
            .putLong(KEY_DRIVE_MODE_SINCE, if (active) System.currentTimeMillis() else 0L)
            .commit()
        if (!active) stop()
        else ensure(context)
    }

    fun ensure(context: Context, onReady: (() -> Unit)? = null) {
        val app = context.applicationContext
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { ensure(app, onReady) }
            return
        }
        DriveSafeLog.call("Speech.ensure", "ready=$isReady initializing=$initializing")
        appContext = app
        if (!::audio.isInitialized) {
            audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        }
        if (onReady != null) {
            if (isReady && tts != null) onReady()
            else readyCallbacks.add(onReady)
        }
        if (isReady && tts != null) return
        if (initializing) return
        startEngine(app)
    }

    fun ensureFresh(context: Context, onReady: (() -> Unit)? = null) {
        val app = context.applicationContext
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { ensureFresh(app, onReady) }
            return
        }
        DriveSafeLog.call("Speech.ensureFresh")
        if (onReady != null) readyCallbacks.add(onReady)
        recreateEngine(retry = null)
    }

    fun speak(text: String, queue: Boolean = false, language: DetectedSpeechLang? = null) {
        if (text.isBlank()) return
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { speak(text, queue, language) }
            return
        }
        DriveSafeLog.call("Speech.speak", "queue=$queue lang=$language text=\"$text\"")
        val resolved = language ?: resolveLanguage(text)
        val engine = tts
        if (!isReady || engine == null) {
            synchronized(pending) { pending.add(PendingUtterance(text, queue, resolved)) }
            if (::appContext.isInitialized) ensure(appContext) else return
            return
        }
        say(engine, text, queue, resolved)
    }

    fun stop() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { stop() }
            return
        }
        DriveSafeLog.call("Speech.stop")
        synchronized(pending) { pending.clear() }
        retryAfterRecreate = null
        runCatching { tts?.stop() }
        abandonFocus()
        releaseWakeLock()
    }

    fun shutdown() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { shutdown() }
            return
        }
        DriveSafeLog.call("Speech.shutdown")
        mainHandler.removeCallbacks(initTimeout)
        stop()
        runCatching { tts?.shutdown() }
        tts = null
        isReady = false
        initializing = false
        activeLocale = null
    }

    override fun onInit(status: Int) {
        DriveSafeLog.call("Speech.onInit", "status=$status")
        mainHandler.removeCallbacks(initTimeout)
        initializing = false
        val engine = tts
        if (engine == null || status != TextToSpeech.SUCCESS) {
            DriveSafeLog.call("Speech.onInit", "failed — clearing engine")
            tts = null
            isReady = false
            return
        }

        engine.setAudioAttributes(attrs)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                DriveSafeLog.call("Speech.onStart", "id=$utteranceId")
                acquireWakeLock()
            }

            override fun onDone(utteranceId: String?) {
                DriveSafeLog.call("Speech.onDone", "id=$utteranceId")
                abandonFocus()
                releaseWakeLock()
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                DriveSafeLog.call("Speech.onError", "id=$utteranceId")
                abandonFocus()
                releaseWakeLock()
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                DriveSafeLog.call("Speech.onError", "id=$utteranceId code=$errorCode")
                abandonFocus()
                releaseWakeLock()
            }
        })

        isEnglishAvailable = isLanguageSupported(engine, englishLocale)
        isPolishAvailable = isLanguageSupported(engine, polishLocale)
        applyLanguage(engine, DetectedSpeechLang.ENGLISH)
        isReady = true
        DriveSafeLog.call(
            "Speech.onInit",
            "en=$isEnglishAvailable pl=$isPolishAvailable"
        )

        val recreate = retryAfterRecreate
        retryAfterRecreate = null
        val queued = synchronized(pending) { pending.toList().also { pending.clear() } }
        if (recreate != null) {
            say(engine, recreate.text, recreate.queue, recreate.language)
        }
        queued.forEachIndexed { index, item ->
            say(engine, item.text, queue = recreate != null || index > 0 || item.queue, item.language)
        }
        val callbacks = ArrayList<() -> Unit>(readyCallbacks.size).also {
            while (readyCallbacks.isNotEmpty()) it.add(readyCallbacks.removeFirst())
        }
        callbacks.forEach { runCatching { it.invoke() } }
    }

    private val initTimeout = Runnable {
        if (!isReady) {
            DriveSafeLog.call("Speech.initTimeout", "TTS init stuck — recreating")
            recreatingFromTimeout()
        }
    }

    private fun recreatingFromTimeout() {
        initializing = false
        runCatching { tts?.shutdown() }
        tts = null
        if (::appContext.isInitialized) startEngine(appContext)
    }

    private fun startEngine(app: Context) {
        DriveSafeLog.call("Speech.startEngine")
        appContext = app
        if (!::audio.isInitialized) {
            audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        }
        isReady = false
        initializing = true
        activeLocale = null
        tts = TextToSpeech(app, this)
        mainHandler.removeCallbacks(initTimeout)
        mainHandler.postDelayed(initTimeout, INIT_TIMEOUT_MS)
    }

    private fun resolveLanguage(text: String): DetectedSpeechLang {
        val preference = if (::appContext.isInitialized) {
            DrivePrefs.ttsLanguagePreference(appContext)
        } else {
            TtsLanguagePreference.AUTO
        }
        return LanguageDetector.resolve(preference, text)
    }

    private fun say(
        engine: TextToSpeech,
        text: String,
        queue: Boolean,
        language: DetectedSpeechLang
    ) {
        val used = applyLanguage(engine, language)
        DriveSafeLog.call("Speech.say", "queue=$queue lang=$used text=\"$text\"")
        acquireWakeLock()
        requestFocus()
        if (!focusGranted) {
            DriveSafeLog.call("Speech.say", "audio focus not granted — speaking anyway")
        }
        val mode = if (queue) TextToSpeech.QUEUE_ADD else TextToSpeech.QUEUE_FLUSH
        val params = Bundle().apply {
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
        }
        val result = engine.speak(text, mode, params, "drive_safe_${System.nanoTime()}")
        if (result == TextToSpeech.ERROR) {
            DriveSafeLog.call("Speech.say", "speak ERROR — recreating TTS")
            recreateEngine(PendingUtterance(text, queue = false, language))
        }
    }

    private fun recreateEngine(retry: PendingUtterance?) {
        DriveSafeLog.call("Speech.recreateEngine", "retry=${retry != null}")
        mainHandler.removeCallbacks(initTimeout)
        retryAfterRecreate = retry
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
        isReady = false
        initializing = false
        activeLocale = null
        if (::appContext.isInitialized) startEngine(appContext)
    }

    private fun applyLanguage(engine: TextToSpeech, language: DetectedSpeechLang): DetectedSpeechLang {
        val requested = when (language) {
            DetectedSpeechLang.POLISH ->
                if (isPolishAvailable) DetectedSpeechLang.POLISH else DetectedSpeechLang.ENGLISH
            DetectedSpeechLang.ENGLISH ->
                if (isEnglishAvailable) DetectedSpeechLang.ENGLISH else {
                    if (isPolishAvailable) DetectedSpeechLang.POLISH else DetectedSpeechLang.ENGLISH
                }
        }
        val locale = when (requested) {
            DetectedSpeechLang.POLISH -> polishLocale
            DetectedSpeechLang.ENGLISH -> englishLocale
        }
        if (activeLocale != locale) {
            val result = engine.setLanguage(locale)
            DriveSafeLog.call("Speech.applyLanguage", "locale=$locale result=$result")
            if (result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED) {
                activeLocale = locale
            }
        }
        return requested
    }

    private fun isLanguageSupported(engine: TextToSpeech, locale: Locale): Boolean {
        val result = engine.isLanguageAvailable(locale)
        return result >= TextToSpeech.LANG_AVAILABLE
    }

    private fun requestFocus() {
        if (!::audio.isInitialized) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener { change ->
                    DriveSafeLog.call("Speech.audioFocusChange", "change=$change")
                    focusGranted = change == AudioManager.AUDIOFOCUS_GAIN ||
                        change == AudioManager.AUDIOFOCUS_GAIN_TRANSIENT ||
                        change == AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                }
                .setAcceptsDelayedFocusGain(true)
                .build()
                .also { focus = it }
            val result = audio.requestAudioFocus(request)
            focusGranted = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED ||
                result == AudioManager.AUDIOFOCUS_REQUEST_DELAYED
            DriveSafeLog.call("Speech.requestFocus", "result=$result granted=$focusGranted")
        }
    }

    private fun acquireWakeLock() {
        if (!::appContext.isInitialized) return
        val pm = appContext.getSystemService(PowerManager::class.java) ?: return
        if (wakeLock == null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DriveSafe:speech").apply {
                setReferenceCounted(false)
            }
        }
        runCatching { wakeLock?.acquire(60_000L) }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
    }

    private fun abandonFocus() {
        if (::audio.isInitialized && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focus?.let { audio.abandonAudioFocusRequest(it) }
            focus = null
            focusGranted = false
        }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private data class PendingUtterance(
        val text: String,
        val queue: Boolean,
        val language: DetectedSpeechLang
    )
}
