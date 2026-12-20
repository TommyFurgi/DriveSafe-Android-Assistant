package com.example.drivesafeassistant.utils

import android.content.Context

object DrivePrefs {
    private const val PREFS = "drive_safe_prefs"
    private const val KEY_AUTO_DETECT = "auto_detect_enabled"
    private const val KEY_DETECT_CYCLING = "detect_cycling_enabled"
    private const val KEY_EXIT_TIMEOUT_MIN = "exit_timeout_minutes"
    private const val KEY_IN_VEHICLE = "in_vehicle"
    private const val KEY_IN_VEHICLE_SINCE = "in_vehicle_since"
    private const val KEY_ON_BICYCLE = "on_bicycle"
    private const val KEY_ON_BICYCLE_SINCE = "on_bicycle_since"
    private const val KEY_PROMPT_DECLINED = "prompt_declined_until_exit"
    private const val KEY_PROMPT_PENDING = "prompt_pending"
    private const val KEY_CAR_BT_CONNECTED = "car_bt_connected"
    private const val KEY_CAR_MODE = "car_mode_active"
    private const val KEY_PENDING_EXIT_AT = "pending_exit_disable_at"
    private const val KEY_TTS_LANGUAGE = "tts_language_preference"
    private const val KEY_PENDING_BT_ADDRESS = "pending_bt_address"
    private const val KEY_PENDING_BT_NAME = "pending_bt_name"
    private const val KEY_SESSION_BT_TRUSTED = "session_bt_trusted"

    const val EXIT_TIMEOUT_MANUAL = 0
    const val DEFAULT_EXIT_TIMEOUT_MINUTES = 5
    val EXIT_TIMEOUT_MINUTE_OPTIONS = listOf(1, 2, 5, 10)

    fun isAutoDetectEnabled(context: Context) =
        prefs(context).getBoolean(KEY_AUTO_DETECT, true)

    fun setAutoDetectEnabled(context: Context, enabled: Boolean) {
        DriveSafeLog.call("DrivePrefs.setAutoDetectEnabled", "enabled=$enabled")
        prefs(context).edit().putBoolean(KEY_AUTO_DETECT, enabled).apply()
    }

    fun isCyclingDetectEnabled(context: Context) =
        prefs(context).getBoolean(KEY_DETECT_CYCLING, true)

    fun setCyclingDetectEnabled(context: Context, enabled: Boolean) {
        DriveSafeLog.call("DrivePrefs.setCyclingDetectEnabled", "enabled=$enabled")
        prefs(context).edit().putBoolean(KEY_DETECT_CYCLING, enabled).apply()
    }

    fun exitTimeoutMinutes(context: Context) =
        prefs(context).getInt(KEY_EXIT_TIMEOUT_MIN, DEFAULT_EXIT_TIMEOUT_MINUTES)

    fun isExitTimeoutManual(context: Context) =
        exitTimeoutMinutes(context) == EXIT_TIMEOUT_MANUAL

    fun setExitTimeoutMinutes(context: Context, minutes: Int) {
        val value = when {
            minutes == EXIT_TIMEOUT_MANUAL -> EXIT_TIMEOUT_MANUAL
            else -> EXIT_TIMEOUT_MINUTE_OPTIONS.minByOrNull { kotlin.math.abs(it - minutes) }
                ?: DEFAULT_EXIT_TIMEOUT_MINUTES
        }
        DriveSafeLog.call("DrivePrefs.setExitTimeoutMinutes", "minutes=$value")
        prefs(context).edit().putInt(KEY_EXIT_TIMEOUT_MIN, value).apply()
    }

    fun isInVehicle(context: Context) =
        prefs(context).getBoolean(KEY_IN_VEHICLE, false)

    fun inVehicleSince(context: Context) =
        prefs(context).getLong(KEY_IN_VEHICLE_SINCE, 0L)

    fun setInVehicle(context: Context, inVehicle: Boolean) {
        DriveSafeLog.call("DrivePrefs.setInVehicle", "inVehicle=$inVehicle")
        prefs(context).edit()
            .putBoolean(KEY_IN_VEHICLE, inVehicle)
            .putLong(KEY_IN_VEHICLE_SINCE, if (inVehicle) System.currentTimeMillis() else 0L)
            .apply()
    }

    fun isOnBicycle(context: Context) =
        prefs(context).getBoolean(KEY_ON_BICYCLE, false)

    fun onBicycleSince(context: Context) =
        prefs(context).getLong(KEY_ON_BICYCLE_SINCE, 0L)

    fun setOnBicycle(context: Context, onBicycle: Boolean) {
        DriveSafeLog.call("DrivePrefs.setOnBicycle", "onBicycle=$onBicycle")
        prefs(context).edit()
            .putBoolean(KEY_ON_BICYCLE, onBicycle)
            .putLong(KEY_ON_BICYCLE_SINCE, if (onBicycle) System.currentTimeMillis() else 0L)
            .apply()
    }

    fun isPromptDeclinedUntilExit(context: Context) =
        prefs(context).getBoolean(KEY_PROMPT_DECLINED, false)

    fun setPromptDeclinedUntilExit(context: Context, declined: Boolean) {
        DriveSafeLog.call("DrivePrefs.setPromptDeclinedUntilExit", "declined=$declined")
        prefs(context).edit().putBoolean(KEY_PROMPT_DECLINED, declined).apply()
    }

    fun isPromptPending(context: Context) =
        prefs(context).getBoolean(KEY_PROMPT_PENDING, false)

    fun setPromptPending(context: Context, pending: Boolean) {
        prefs(context).edit().putBoolean(KEY_PROMPT_PENDING, pending).apply()
    }

    fun isCarBluetoothConnected(context: Context) =
        prefs(context).getBoolean(KEY_CAR_BT_CONNECTED, false)

    fun setCarBluetoothConnected(context: Context, connected: Boolean) {
        prefs(context).edit().putBoolean(KEY_CAR_BT_CONNECTED, connected).apply()
    }

    fun isCarModeActive(context: Context) =
        prefs(context).getBoolean(KEY_CAR_MODE, false)

    fun setCarModeActive(context: Context, active: Boolean) {
        prefs(context).edit().putBoolean(KEY_CAR_MODE, active).apply()
    }

    fun pendingExitDisableAt(context: Context) =
        prefs(context).getLong(KEY_PENDING_EXIT_AT, 0L)

    fun setPendingExitDisableAt(context: Context, atMillis: Long) {
        prefs(context).edit().putLong(KEY_PENDING_EXIT_AT, atMillis).apply()
    }

    fun ttsLanguagePreference(context: Context) =
        TtsLanguagePreference.fromStorage(
            prefs(context).getString(KEY_TTS_LANGUAGE, TtsLanguagePreference.AUTO.name)
        )

    fun setTtsLanguagePreference(context: Context, preference: TtsLanguagePreference) {
        DriveSafeLog.call("DrivePrefs.setTtsLanguagePreference", preference.name)
        prefs(context).edit().putString(KEY_TTS_LANGUAGE, preference.name).apply()
    }

    fun pendingBluetoothAddress(context: Context) =
        prefs(context).getString(KEY_PENDING_BT_ADDRESS, null)

    fun pendingBluetoothName(context: Context) =
        prefs(context).getString(KEY_PENDING_BT_NAME, null)

    fun setPendingBluetooth(context: Context, address: String?, name: String?) {
        prefs(context).edit()
            .putString(KEY_PENDING_BT_ADDRESS, address)
            .putString(KEY_PENDING_BT_NAME, name)
            .apply()
    }

    fun sessionTrustedBluetoothAddresses(context: Context): Set<String> {
        val raw = prefs(context).getString(KEY_SESSION_BT_TRUSTED, "").orEmpty()
        if (raw.isBlank()) return emptySet()
        return raw.split(',').map { it.trim().uppercase() }.filter { it.isNotEmpty() }.toSet()
    }

    fun addSessionTrustedBluetooth(context: Context, address: String) {
        val next = sessionTrustedBluetoothAddresses(context) + address.trim().uppercase()
        prefs(context).edit().putString(KEY_SESSION_BT_TRUSTED, next.joinToString(",")).apply()
    }

    fun removeSessionTrustedBluetooth(context: Context, address: String) {
        val next = sessionTrustedBluetoothAddresses(context) - address.trim().uppercase()
        prefs(context).edit().putString(KEY_SESSION_BT_TRUSTED, next.joinToString(",")).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
