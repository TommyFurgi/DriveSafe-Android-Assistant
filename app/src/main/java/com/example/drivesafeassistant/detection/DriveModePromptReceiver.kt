package com.example.drivesafeassistant.detection

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.drivesafeassistant.utils.DriveSafeLog

class DriveModePromptReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            ACTION_ENABLE -> {
                DriveSafeLog.call("DriveModePromptReceiver", "ENABLE")
                VehicleDetectionController.onPromptEnable(context)
            }
            ACTION_DECLINE -> {
                DriveSafeLog.call("DriveModePromptReceiver", "DECLINE")
                VehicleDetectionController.onPromptDecline(context)
            }
        }
    }

    companion object {
        const val ACTION_ENABLE = "com.example.drivesafeassistant.action.PROMPT_ENABLE_DRIVE_MODE"
        const val ACTION_DECLINE = "com.example.drivesafeassistant.action.PROMPT_DECLINE_DRIVE_MODE"
    }
}
