package com.example.drivesafeassistant.detection

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.drivesafeassistant.utils.DrivePrefs
import com.example.drivesafeassistant.utils.DriveSafeLog

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        DriveSafeLog.call("BootCompletedReceiver", "auto=${DrivePrefs.isAutoDetectEnabled(context)}")
        DrivePrefs.setInVehicle(context, false)
        DrivePrefs.setOnBicycle(context, false)
        if (DrivePrefs.isAutoDetectEnabled(context)) {
            VehicleDetectionController.start(context)
        }
    }
}
