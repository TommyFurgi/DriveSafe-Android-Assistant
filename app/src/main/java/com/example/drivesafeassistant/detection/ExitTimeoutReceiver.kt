package com.example.drivesafeassistant.detection

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.drivesafeassistant.utils.DriveSafeLog

class ExitTimeoutReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        DriveSafeLog.call("ExitTimeoutReceiver.onReceive")
        VehicleDetectionController.onExitTimeoutFired(context)
    }
}
