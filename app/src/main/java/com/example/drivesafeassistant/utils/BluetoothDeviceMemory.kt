package com.example.drivesafeassistant.utils

import android.content.Context

enum class BluetoothDeviceChoice {
    UNKNOWN,
    CAR,
    SKIP
}

object BluetoothDeviceMemory {
    private const val PREFS = "drive_safe_bt_devices"
    private const val PREFIX = "choice_"
    private const val NAME_PREFIX = "name_"

    fun choice(context: Context, address: String): BluetoothDeviceChoice {
        val raw = prefs(context).getString(PREFIX + normalize(address), null) ?: return BluetoothDeviceChoice.UNKNOWN
        return runCatching { BluetoothDeviceChoice.valueOf(raw) }.getOrDefault(BluetoothDeviceChoice.UNKNOWN)
    }

    fun remember(context: Context, address: String, choice: BluetoothDeviceChoice, name: String? = null) {
        val key = normalize(address)
        DriveSafeLog.call("BluetoothDeviceMemory.remember", "addr=$key choice=$choice")
        prefs(context).edit()
            .putString(PREFIX + key, choice.name)
            .apply {
                if (!name.isNullOrBlank()) putString(NAME_PREFIX + key, name)
            }
            .apply()
    }

    fun savedName(context: Context, address: String): String? =
        prefs(context).getString(NAME_PREFIX + normalize(address), null)

    fun forget(context: Context, address: String) {
        val key = normalize(address)
        prefs(context).edit()
            .remove(PREFIX + key)
            .remove(NAME_PREFIX + key)
            .apply()
    }

    fun rememberedCarAddresses(context: Context): Set<String> {
        return prefs(context).all.mapNotNull { (key, value) ->
            if (!key.startsWith(PREFIX)) return@mapNotNull null
            if (value != BluetoothDeviceChoice.CAR.name) return@mapNotNull null
            key.removePrefix(PREFIX)
        }.toSet()
    }

    private fun normalize(address: String) = address.trim().uppercase()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
