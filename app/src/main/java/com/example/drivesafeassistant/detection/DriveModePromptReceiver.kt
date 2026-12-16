package com.example.drivesafeassistant.detection

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.drivesafeassistant.utils.DriveSafeLog

class DriveModePromptReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val address = intent.getStringExtra(EXTRA_ADDRESS)
        val name = intent.getStringExtra(EXTRA_NAME)
        DriveSafeLog.call("DriveModePromptReceiver", "action=$action addr=$address")
        when (action) {
            ACTION_ENABLE -> VehicleDetectionController.onPromptEnable(context)
            ACTION_DECLINE -> VehicleDetectionController.onPromptDecline(context)
            ACTION_BT_ALWAYS ->
                VehicleDetectionController.onBluetoothPromptAlways(context, address, name)
            ACTION_BT_ENABLE_ONCE ->
                VehicleDetectionController.onBluetoothPromptEnableOnce(context, address, name)
            ACTION_BT_NEVER ->
                VehicleDetectionController.onBluetoothPromptNever(context, address, name)
        }
    }

    companion object {
        const val ACTION_ENABLE = "com.example.drivesafeassistant.action.PROMPT_ENABLE_DRIVE_MODE"
        const val ACTION_DECLINE = "com.example.drivesafeassistant.action.PROMPT_DECLINE_DRIVE_MODE"
        const val ACTION_BT_ALWAYS = "com.example.drivesafeassistant.action.PROMPT_BT_ALWAYS"
        const val ACTION_BT_ENABLE_ONCE = "com.example.drivesafeassistant.action.PROMPT_BT_ENABLE_ONCE"
        const val ACTION_BT_NEVER = "com.example.drivesafeassistant.action.PROMPT_BT_NEVER"
        const val EXTRA_ADDRESS = "bt_address"
        const val EXTRA_NAME = "bt_name"
    }
}
