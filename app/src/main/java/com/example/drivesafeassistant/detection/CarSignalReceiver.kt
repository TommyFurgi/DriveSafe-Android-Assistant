package com.example.drivesafeassistant.detection

import android.app.UiModeManager
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.drivesafeassistant.utils.DriveSafeLog

object CarSignalReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> {
                val device = deviceFrom(intent) ?: return
                if (!CarBluetoothDetector.isAudioLike(device)) return
                DriveSafeLog.call(
                    "CarSignalReceiver",
                    "ACL_CONNECTED ${device.address}"
                )
                VehicleDetectionController.onBluetoothDeviceConnected(context, device)
            }
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                val device = deviceFrom(intent) ?: return
                if (!CarBluetoothDetector.isAudioLike(device)) return
                DriveSafeLog.call(
                    "CarSignalReceiver",
                    "ACL_DISCONNECTED ${device.address}"
                )
                VehicleDetectionController.onBluetoothDeviceDisconnected(context, device)
            }
            UiModeManager.ACTION_ENTER_CAR_MODE -> {
                DriveSafeLog.call("CarSignalReceiver", "ENTER_CAR_MODE")
                VehicleDetectionController.onCarModeChanged(context, active = true)
            }
            UiModeManager.ACTION_EXIT_CAR_MODE -> {
                DriveSafeLog.call("CarSignalReceiver", "EXIT_CAR_MODE")
                VehicleDetectionController.onCarModeChanged(context, active = false)
            }
        }
    }

    private fun deviceFrom(intent: Intent): BluetoothDevice? {
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
    }
}
