package com.example.drivesafeassistant.detection

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.drivesafeassistant.utils.DriveSafeLog

object CarBluetoothDetector {

    fun hasPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isLikelyCarConnected(context: Context): Boolean {
        if (!hasPermission(context)) {
            DriveSafeLog.call("CarBluetoothDetector", "missing BLUETOOTH_CONNECT")
            return false
        }
        return runCatching {
            val manager = context.getSystemService(BluetoothManager::class.java) ?: return false
            val adapter = manager.adapter ?: return false
            if (!adapter.isEnabled) return false

            val connectedProfiles = listOf(
                BluetoothProfile.HEADSET,
                BluetoothProfile.A2DP
            ).any { profile ->
                runCatching {
                    adapter.getProfileConnectionState(profile) == BluetoothAdapter.STATE_CONNECTED
                }.getOrDefault(false)
            }

            val bondedCar = adapter.bondedDevices.orEmpty().any { device ->
                isLikelyCarDevice(device) && isDeviceConnected(device)
            }

            val result = connectedProfiles || bondedCar
            DriveSafeLog.call(
                "CarBluetoothDetector.isLikelyCarConnected",
                "profiles=$connectedProfiles bondedCar=$bondedCar result=$result"
            )
            result
        }.getOrDefault(false)
    }

    private fun isLikelyCarDevice(device: BluetoothDevice): Boolean {
        val btClass = device.bluetoothClass ?: return false
        val major = btClass.majorDeviceClass
        if (major == BluetoothClass.Device.Major.AUDIO_VIDEO) return true
        val deviceClass = btClass.deviceClass
        return deviceClass == BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO ||
            deviceClass == BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE ||
            deviceClass == BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET
    }

    private fun isDeviceConnected(device: BluetoothDevice): Boolean {
        return runCatching {
            val method = device.javaClass.getMethod("isConnected")
            method.invoke(device) as? Boolean ?: false
        }.getOrDefault(false)
    }
}
