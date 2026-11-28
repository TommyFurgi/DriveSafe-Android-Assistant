package com.example.drivesafeassistant.detection

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.drivesafeassistant.utils.DriveSafeLog
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity

class VehicleTransitionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!ActivityTransitionResult.hasResult(intent)) return
        val result = ActivityTransitionResult.extractResult(intent) ?: return

        for (event in result.transitionEvents) {
            if (event.activityType != DetectedActivity.IN_VEHICLE) continue
            DriveSafeLog.call(
                "VehicleTransitionReceiver",
                "transition=${event.transitionType} type=${event.activityType}"
            )
            when (event.transitionType) {
                ActivityTransition.ACTIVITY_TRANSITION_ENTER ->
                    VehicleDetectionController.onVehicleEnter(context)
                ActivityTransition.ACTIVITY_TRANSITION_EXIT ->
                    VehicleDetectionController.onVehicleExit(context)
            }
        }
    }
}
