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
            DriveSafeLog.call(
                "VehicleTransitionReceiver",
                "transition=${event.transitionType} type=${event.activityType}"
            )
            when {
                event.activityType == DetectedActivity.IN_VEHICLE &&
                    event.transitionType == ActivityTransition.ACTIVITY_TRANSITION_ENTER ->
                    VehicleDetectionController.onVehicleEnter(context)

                event.activityType == DetectedActivity.IN_VEHICLE &&
                    event.transitionType == ActivityTransition.ACTIVITY_TRANSITION_EXIT ->
                    VehicleDetectionController.onVehicleExit(context)

                event.activityType == DetectedActivity.ON_BICYCLE &&
                    event.transitionType == ActivityTransition.ACTIVITY_TRANSITION_ENTER ->
                    VehicleDetectionController.onBicycleEnter(context)

                event.activityType == DetectedActivity.ON_BICYCLE &&
                    event.transitionType == ActivityTransition.ACTIVITY_TRANSITION_EXIT ->
                    VehicleDetectionController.onBicycleExit(context)

                event.transitionType == ActivityTransition.ACTIVITY_TRANSITION_ENTER &&
                    event.activityType in NON_VEHICLE_CLEAR_TYPES ->
                    VehicleDetectionController.onNonVehicleActivity(context, event.activityType)
            }
        }
    }

    companion object {
        private val NON_VEHICLE_CLEAR_TYPES = setOf(
            DetectedActivity.STILL,
            DetectedActivity.WALKING,
            DetectedActivity.ON_FOOT,
            DetectedActivity.RUNNING
        )
    }
}
