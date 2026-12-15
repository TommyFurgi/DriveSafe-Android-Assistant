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
import com.example.drivesafeassistant.utils.BluetoothDeviceChoice
import com.example.drivesafeassistant.utils.BluetoothDeviceMemory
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

    fun isRememberedCarConnected(context: Context): Boolean {
        val cars = BluetoothDeviceMemory.rememberedCarAddresses(context)
        if (cars.isEmpty()) return false
        return connectedAudioDevices(context).any { it.address.uppercase() in cars }
    }

    fun connectedAudioDevices(context: Context): List<BluetoothDevice> {
        if (!hasPermission(context)) {
            DriveSafeLog.call("CarBluetoothDetector", "missing BLUETOOTH_CONNECT")
            return emptyList()
        }
        return runCatching {
            val manager = context.getSystemService(BluetoothManager::class.java) ?: return emptyList()
            val adapter = manager.adapter ?: return emptyList()
            if (!adapter.isEnabled) return emptyList()

            adapter.bondedDevices.orEmpty()
                .filter { isAudioLike(it) && isDeviceConnected(it) }
                .distinctBy { it.address.uppercase() }
        }.getOrDefault(emptyList())
    }

    fun isAudioLike(device: BluetoothDevice): Boolean {
        val btClass = device.bluetoothClass ?: return true
        val major = btClass.majorDeviceClass
        if (major == BluetoothClass.Device.Major.AUDIO_VIDEO) return true
        val deviceClass = btClass.deviceClass
        return deviceClass == BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO ||
            deviceClass == BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE ||
            deviceClass == BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET ||
            deviceClass == BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES ||
            deviceClass == BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER
    }

    fun isProfileConnected(context: Context): Boolean {
        if (!hasPermission(context)) return false
        return runCatching {
            val manager = context.getSystemService(BluetoothManager::class.java) ?: return false
            val adapter = manager.adapter ?: return false
            if (!adapter.isEnabled) return false
            listOf(BluetoothProfile.HEADSET, BluetoothProfile.A2DP).any { profile ->
                runCatching {
                    adapter.getProfileConnectionState(profile) == BluetoothAdapter.STATE_CONNECTED
                }.getOrDefault(false)
            }
        }.getOrDefault(false)
    }

    fun displayName(device: BluetoothDevice): String {
        val name = runCatching { device.name }.getOrNull()?.trim().orEmpty()
        return name.ifEmpty { device.address }
    }

    fun choiceFor(context: Context, device: BluetoothDevice): BluetoothDeviceChoice =
        BluetoothDeviceMemory.choice(context, device.address)

    private fun isDeviceConnected(device: BluetoothDevice): Boolean {
        return runCatching {
            val method = device.javaClass.getMethod("isConnected")
            method.invoke(device) as? Boolean ?: false
        }.getOrDefault(false)
    }
}
