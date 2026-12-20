package com.example.drivesafeassistant.detection

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.app.UiModeManager
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.example.drivesafeassistant.services.DriveModeSpeechService
import com.example.drivesafeassistant.services.NotificationReaderService
import com.example.drivesafeassistant.utils.BluetoothDeviceChoice
import com.example.drivesafeassistant.utils.BluetoothDeviceMemory
import com.example.drivesafeassistant.utils.DrivePrefs
import com.example.drivesafeassistant.utils.DriveSafeLog
import com.example.drivesafeassistant.utils.Speech
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.DetectedActivity

object VehicleDetectionController {

    const val ACTION_STATE_CHANGED = "com.example.drivesafeassistant.action.VEHICLE_STATE_CHANGED"
    private const val EXIT_ALARM_REQUEST = 42
    private const val TRANSITION_REQUEST = 43
    private const val IN_VEHICLE_STALE_MS = 15 * 60_000L

    private val NON_VEHICLE_ACTIVITY_TYPES = intArrayOf(
        DetectedActivity.STILL,
        DetectedActivity.WALKING,
        DetectedActivity.ON_FOOT,
        DetectedActivity.RUNNING
    )

    @Volatile
    private var carSignalsRegistered = false
    private val mainHandler = Handler(Looper.getMainLooper())

    fun hasActivityPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun start(context: Context) {
        val app = context.applicationContext
        if (!DrivePrefs.isAutoDetectEnabled(app)) {
            DriveSafeLog.call("VehicleDetection.start", "auto detect off — unregistering")
            stop(app)
            return
        }

        registerCarSignalReceiver(app)
        syncCarMode(app)

        if (!hasActivityPermission(app)) {
            DriveSafeLog.call("VehicleDetection.start", "missing ACTIVITY_RECOGNITION")
            maybePrompt(app, "start without activity permission")
            notifyStateChanged(app)
            return
        }


        val transitions = buildList {
            add(
                ActivityTransition.Builder()
                    .setActivityType(DetectedActivity.IN_VEHICLE)
                    .setActivityTransition(ActivityTransition.ACTIVITY_TRANSITION_ENTER)
                    .build()
            )
            add(
                ActivityTransition.Builder()
                    .setActivityType(DetectedActivity.IN_VEHICLE)
                    .setActivityTransition(ActivityTransition.ACTIVITY_TRANSITION_EXIT)
                    .build()
            )
            if (DrivePrefs.isCyclingDetectEnabled(app)) {
                add(
                    ActivityTransition.Builder()
                        .setActivityType(DetectedActivity.ON_BICYCLE)
                        .setActivityTransition(ActivityTransition.ACTIVITY_TRANSITION_ENTER)
                        .build()
                )
                add(
                    ActivityTransition.Builder()
                        .setActivityType(DetectedActivity.ON_BICYCLE)
                        .setActivityTransition(ActivityTransition.ACTIVITY_TRANSITION_EXIT)
                        .build()
                )
            } else if (DrivePrefs.isOnBicycle(app)) {
                DrivePrefs.setOnBicycle(app, false)
                onDrivingSignalLost(app, "cycling detect off")
            }
            for (type in NON_VEHICLE_ACTIVITY_TYPES) {
                add(
                    ActivityTransition.Builder()
                        .setActivityType(type)
                        .setActivityTransition(ActivityTransition.ACTIVITY_TRANSITION_ENTER)
                        .build()
                )
            }
        }
        val request = ActivityTransitionRequest(transitions)

        ActivityRecognition.getClient(app)
            .requestActivityTransitionUpdates(request, transitionPendingIntent(app))
            .addOnSuccessListener {
                DriveSafeLog.call("VehicleDetection.start", "transitions registered")
                refreshSignals(app)
            }
            .addOnFailureListener { error ->
                DriveSafeLog.call("VehicleDetection.start", "failed: ${error.message}")
                refreshSignals(app)
            }
    }

    fun stop(context: Context) {
        val app = context.applicationContext
        ActivityRecognition.getClient(app)
            .removeActivityTransitionUpdates(transitionPendingIntent(app))
            .addOnSuccessListener {
                DriveSafeLog.call("VehicleDetection.stop", "transitions removed")
            }
            .addOnFailureListener { error ->
                DriveSafeLog.call("VehicleDetection.stop", "failed: ${error.message}")
            }
        unregisterCarSignalReceiver(app)
        cancelExitTimeout(app)
        DriveModePromptNotifier.dismiss(app)
    }

    fun onVehicleEnter(context: Context) {
        val app = context.applicationContext
        DriveSafeLog.call("VehicleDetection.onVehicleEnter")
        cancelExitTimeout(app)
        DrivePrefs.setInVehicle(app, true)
        DrivePrefs.setOnBicycle(app, false)
        DrivePrefs.setPendingExitDisableAt(app, 0L)
        maybePrompt(app, "in_vehicle enter")
        notifyStateChanged(app)
    }

    fun onVehicleExit(context: Context) {
        val app = context.applicationContext
        DriveSafeLog.call("VehicleDetection.onVehicleExit")
        DrivePrefs.setInVehicle(app, false)
        onDrivingSignalLost(app, "in_vehicle exit")
    }

    fun onBicycleEnter(context: Context) {
        val app = context.applicationContext
        if (!DrivePrefs.isCyclingDetectEnabled(app)) return
        DriveSafeLog.call("VehicleDetection.onBicycleEnter")
        cancelExitTimeout(app)
        DrivePrefs.setOnBicycle(app, true)
        DrivePrefs.setInVehicle(app, false)
        DrivePrefs.setPendingExitDisableAt(app, 0L)
        maybePrompt(app, "bicycle enter")
        notifyStateChanged(app)
    }

    fun onBicycleExit(context: Context) {
        val app = context.applicationContext
        DriveSafeLog.call("VehicleDetection.onBicycleExit")
        DrivePrefs.setOnBicycle(app, false)
        onDrivingSignalLost(app, "bicycle exit")
    }

    fun onNonVehicleActivity(context: Context, activityType: Int) {
        val app = context.applicationContext
        val wasRiding = DrivePrefs.isInVehicle(app) || DrivePrefs.isOnBicycle(app)
        if (!wasRiding) return
        DriveSafeLog.call("VehicleDetection.onNonVehicleActivity", "type=$activityType")
        DrivePrefs.setInVehicle(app, false)
        DrivePrefs.setOnBicycle(app, false)
        onDrivingSignalLost(app, "left ride via activity=$activityType")
    }

    fun onBluetoothDeviceConnected(context: Context, device: BluetoothDevice) {
        val app = context.applicationContext
        if (!DrivePrefs.isAutoDetectEnabled(app)) return
        val address = device.address ?: return
        val name = CarBluetoothDetector.displayName(device)
        when (BluetoothDeviceMemory.choice(app, address)) {
            BluetoothDeviceChoice.SKIP -> {
                DriveSafeLog.call("VehicleDetection.btConnected", "skip $name")
                syncCarBluetooth(app)
                notifyStateChanged(app)
            }
            BluetoothDeviceChoice.CAR -> {
                DriveSafeLog.call("VehicleDetection.btConnected", "remembered car $name")
                syncCarBluetooth(app)
                cancelExitTimeout(app)
                DrivePrefs.setPendingExitDisableAt(app, 0L)
                if (!Speech.isDriveModeOn(app)) {
                    enableDriveMode(app, speak = true, reason = "remembered car BT")
                }
                notifyStateChanged(app)
            }
            BluetoothDeviceChoice.UNKNOWN -> {
                DriveSafeLog.call("VehicleDetection.btConnected", "ask $name")
                syncCarBluetooth(app)
                if (Speech.isDriveModeOn(app) || DrivePrefs.isPromptPending(app)) {
                    notifyStateChanged(app)
                    return
                }
                DriveModePromptNotifier.showForBluetooth(app, address, name)
                notifyStateChanged(app)
            }
        }
    }

    fun onBluetoothDeviceDisconnected(context: Context, device: BluetoothDevice) {
        val app = context.applicationContext
        val address = device.address ?: return
        DrivePrefs.removeSessionTrustedBluetooth(app, address)
        val wasCar = DrivePrefs.isCarBluetoothConnected(app)
        syncCarBluetooth(app)
        if (wasCar && !DrivePrefs.isCarBluetoothConnected(app)) {
            onDrivingSignalLost(app, "car bluetooth lost")
        } else {
            notifyStateChanged(app)
        }
    }

    fun onBluetoothPromptAlways(context: Context, address: String?, name: String?) {
        val app = context.applicationContext
        val addr = address ?: DrivePrefs.pendingBluetoothAddress(app) ?: return
        val label = name ?: DrivePrefs.pendingBluetoothName(app)
        BluetoothDeviceMemory.remember(app, addr, BluetoothDeviceChoice.CAR, label)
        DrivePrefs.addSessionTrustedBluetooth(app, addr)
        DriveModePromptNotifier.dismiss(app)
        syncCarBluetooth(app)
        cancelExitTimeout(app)
        enableDriveMode(app, speak = true, reason = "bt always")
        notifyStateChanged(app)
    }

    fun onBluetoothPromptEnableOnce(context: Context, address: String?, name: String?) {
        val app = context.applicationContext
        val addr = address ?: DrivePrefs.pendingBluetoothAddress(app) ?: return
        DrivePrefs.addSessionTrustedBluetooth(app, addr)
        DriveModePromptNotifier.dismiss(app)
        syncCarBluetooth(app)
        cancelExitTimeout(app)
        enableDriveMode(app, speak = true, reason = "bt enable once")
        notifyStateChanged(app)
    }

    fun onBluetoothPromptNever(context: Context, address: String?, name: String?) {
        val app = context.applicationContext
        val addr = address ?: DrivePrefs.pendingBluetoothAddress(app) ?: return
        val label = name ?: DrivePrefs.pendingBluetoothName(app)
        BluetoothDeviceMemory.remember(app, addr, BluetoothDeviceChoice.SKIP, label)
        DrivePrefs.removeSessionTrustedBluetooth(app, addr)
        DriveModePromptNotifier.dismiss(app)
        syncCarBluetooth(app)
        notifyStateChanged(app)
    }

    fun onCarModeChanged(context: Context, active: Boolean) {
        val app = context.applicationContext
        DrivePrefs.setCarModeActive(app, active)
        DriveSafeLog.call("VehicleDetection.onCarModeChanged", "active=$active")
        if (active) {
            cancelExitTimeout(app)
            DrivePrefs.setPendingExitDisableAt(app, 0L)
            maybePrompt(app, "car mode")
            notifyStateChanged(app)
        } else {
            onDrivingSignalLost(app, "car mode exit")
        }
    }

    fun onExitTimeoutFired(context: Context) {
        val app = context.applicationContext
        DriveSafeLog.call("VehicleDetection.onExitTimeoutFired", "driving=${isDrivingLikely(app)}")
        DrivePrefs.setPendingExitDisableAt(app, 0L)
        if (DrivePrefs.isExitTimeoutManual(app)) return
        if (isDrivingLikely(app)) return
        DrivePrefs.setPromptDeclinedUntilExit(app, false)
        DriveModePromptNotifier.dismiss(app)
        if (Speech.isDriveModeOn(app)) {
            disableDriveMode(app, speak = true, reason = "exit timeout")
        }
        notifyStateChanged(app)
    }

    fun onPromptEnable(context: Context) {
        val app = context.applicationContext
        DrivePrefs.setPromptDeclinedUntilExit(app, false)
        DriveModePromptNotifier.dismiss(app)
        enableDriveMode(app, speak = true, reason = "prompt enable")
        if (isDrivingLikely(app)) cancelExitTimeout(app) else scheduleExitTimeout(app)
        notifyStateChanged(app)
    }

    fun onPromptDecline(context: Context) {
        val app = context.applicationContext
        DrivePrefs.setPromptDeclinedUntilExit(app, true)
        DriveModePromptNotifier.dismiss(app)
        notifyStateChanged(app)
    }

    fun onManualToggle(context: Context, active: Boolean) {
        val app = context.applicationContext
        DriveModePromptNotifier.dismiss(app)
        if (active) {
            DrivePrefs.setPromptDeclinedUntilExit(app, false)
            enableDriveMode(app, speak = true, reason = "manual on")
            if (isDrivingLikely(app)) {
                cancelExitTimeout(app)
            } else {
                scheduleExitTimeout(app)
            }
        } else {
            cancelExitTimeout(app)
            if (isDrivingLikely(app) && DrivePrefs.isAutoDetectEnabled(app)) {
                DrivePrefs.setPromptDeclinedUntilExit(app, true)
            }
            disableDriveMode(app, speak = true, reason = "manual off")
        }
        notifyStateChanged(app)
    }

    fun onExitTimeoutSettingChanged(context: Context) {
        val app = context.applicationContext
        if (DrivePrefs.isExitTimeoutManual(app)) {
            cancelExitTimeout(app)
            notifyStateChanged(app)
            return
        }
        if (!isDrivingLikely(app) && Speech.isDriveModeOn(app)) {
            scheduleExitTimeout(app)
        }
        notifyStateChanged(app)
    }

    fun refreshSignals(context: Context) {
        val app = context.applicationContext
        syncCarMode(app)
        syncCarBluetooth(app)
        clearStaleInVehicle(app, carBt = DrivePrefs.isCarBluetoothConnected(app))
        clearStaleBicycle(app)
        if (isDrivingLikely(app)) {
            maybePrompt(app, if (DrivePrefs.isOnBicycle(app) && !DrivePrefs.isInVehicle(app)) "bicycle refresh" else "refresh")
        }
        notifyStateChanged(app)
    }

    fun statusLabel(context: Context): String {
        val pendingAt = DrivePrefs.pendingExitDisableAt(context)
        return when {
            !DrivePrefs.isAutoDetectEnabled(context) -> "Auto-detect off"
            DrivePrefs.isPromptPending(context) -> {
                if (DrivePrefs.isOnBicycle(context) && !carSignalsPresent(context)) {
                    "Cycling detected · waiting for your confirmation"
                } else {
                    "Car or cycling detected · waiting for your confirmation"
                }
            }
            pendingAt > 0L && !isDrivingLikely(context) && Speech.isDriveModeOn(context) -> {
                val remainingMin = ((pendingAt - System.currentTimeMillis())
                    .coerceAtLeast(0L) / 60_000L).toInt() + 1
                "Not driving or cycling · Drive Mode turns off in ~${remainingMin} min"
            }
            DrivePrefs.isExitTimeoutManual(context) && Speech.isDriveModeOn(context) &&
                !isDrivingLikely(context) ->
                "Drive Mode on · turn it off yourself (Manual)"
            !isDrivingLikely(context) ->
                if (DrivePrefs.isCyclingDetectEnabled(context)) {
                    "Listening for car / cycling…"
                } else {
                    "Listening for car / driving…"
                }
            DrivePrefs.isPromptDeclinedUntilExit(context) ->
                if (DrivePrefs.isOnBicycle(context) && !carSignalsPresent(context)) {
                    "Cycling detected · Drive Mode skipped for this ride"
                } else {
                    "Car detected · Drive Mode skipped for this trip"
                }
            else -> {
                val bits = buildList {
                    if (DrivePrefs.isCarBluetoothConnected(context)) add("car Bluetooth")
                    if (DrivePrefs.isCarModeActive(context)) add("car mode")
                    if (DrivePrefs.isInVehicle(context)) add("in vehicle")
                    if (DrivePrefs.isOnBicycle(context)) add("cycling")
                }.joinToString(" · ")
                val prefix = if (DrivePrefs.isOnBicycle(context) && !carSignalsPresent(context)) {
                    "Cycling detected"
                } else {
                    "Car detected"
                }
                prefix + if (bits.isNotEmpty()) " · $bits" else ""
            }
        }
    }

    private fun onDrivingSignalLost(context: Context, reason: String) {
        DriveSafeLog.call("VehicleDetection.onDrivingSignalLost", reason)
        if (isDrivingLikely(context)) {
            notifyStateChanged(context)
            return
        }
        DrivePrefs.setPromptDeclinedUntilExit(context, false)
        DriveModePromptNotifier.dismiss(context)
        if (Speech.isDriveModeOn(context)) {
            scheduleExitTimeout(context)
        }
        notifyStateChanged(context)
    }

    private fun maybePrompt(context: Context, reason: String) {
        if (!DrivePrefs.isAutoDetectEnabled(context)) return
        if (!isDrivingLikely(context)) return
        if (Speech.isDriveModeOn(context)) return
        if (DrivePrefs.isPromptDeclinedUntilExit(context)) return
        if (DrivePrefs.isPromptPending(context)) return
        DriveModePromptNotifier.show(context, reason)
    }

    private fun isDrivingLikely(context: Context): Boolean {
        return DrivePrefs.isInVehicle(context) ||
            DrivePrefs.isOnBicycle(context) ||
            DrivePrefs.isCarBluetoothConnected(context) ||
            DrivePrefs.isCarModeActive(context)
    }

    private fun carSignalsPresent(context: Context): Boolean {
        return DrivePrefs.isInVehicle(context) ||
            DrivePrefs.isCarBluetoothConnected(context) ||
            DrivePrefs.isCarModeActive(context)
    }

    private fun clearStaleInVehicle(context: Context, carBt: Boolean) {
        if (!DrivePrefs.isInVehicle(context)) return
        if (carBt || DrivePrefs.isCarModeActive(context)) return
        val since = DrivePrefs.inVehicleSince(context)
        val age = if (since > 0L) System.currentTimeMillis() - since else Long.MAX_VALUE
        if (age < IN_VEHICLE_STALE_MS) return
        DriveSafeLog.call("VehicleDetection.clearStaleInVehicle", "ageMs=$age")
        DrivePrefs.setInVehicle(context, false)
        onDrivingSignalLost(context, "stale in_vehicle")
    }

    private fun clearStaleBicycle(context: Context) {
        if (!DrivePrefs.isOnBicycle(context)) return
        if (!DrivePrefs.isCyclingDetectEnabled(context)) {
            DrivePrefs.setOnBicycle(context, false)
            onDrivingSignalLost(context, "cycling detect off")
            return
        }
        val since = DrivePrefs.onBicycleSince(context)
        val age = if (since > 0L) System.currentTimeMillis() - since else Long.MAX_VALUE
        if (age < IN_VEHICLE_STALE_MS) return
        DriveSafeLog.call("VehicleDetection.clearStaleBicycle", "ageMs=$age")
        DrivePrefs.setOnBicycle(context, false)
        onDrivingSignalLost(context, "stale bicycle")
    }

    private fun syncCarMode(context: Context) {
        val uiMode = context.getSystemService(UiModeManager::class.java)
        val active = uiMode?.currentModeType == Configuration.UI_MODE_TYPE_CAR
        DrivePrefs.setCarModeActive(context, active)
    }

    private fun syncCarBluetooth(context: Context) {
        val connectedDevices = CarBluetoothDetector.connectedAudioDevices(context)
            .map { it.address.uppercase() }
            .toSet()
        // Drop one-time trusts for devices that already disconnected.
        DrivePrefs.sessionTrustedBluetoothAddresses(context)
            .filter { it !in connectedDevices }
            .forEach { DrivePrefs.removeSessionTrustedBluetooth(context, it) }

        val remembered = CarBluetoothDetector.isRememberedCarConnected(context)
        val sessionConnected = DrivePrefs.sessionTrustedBluetoothAddresses(context)
            .any { it in connectedDevices }
        val connected = remembered || sessionConnected
        DrivePrefs.setCarBluetoothConnected(context, connected)
        DriveSafeLog.call(
            "VehicleDetection.syncCarBluetooth",
            "remembered=$remembered session=$sessionConnected"
        )
    }

    private fun registerCarSignalReceiver(context: Context) {
        if (carSignalsRegistered) return
        val filter = IntentFilter().apply {
            addAction(android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(android.bluetooth.BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(UiModeManager.ACTION_ENTER_CAR_MODE)
            addAction(UiModeManager.ACTION_EXIT_CAR_MODE)
        }
        ContextCompat.registerReceiver(
            context,
            CarSignalReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        carSignalsRegistered = true
        DriveSafeLog.call("VehicleDetection.registerCarSignalReceiver")
    }

    private fun unregisterCarSignalReceiver(context: Context) {
        if (!carSignalsRegistered) return
        runCatching { context.unregisterReceiver(CarSignalReceiver) }
        carSignalsRegistered = false
    }

    private fun scheduleExitTimeout(context: Context) {
        if (DrivePrefs.isExitTimeoutManual(context)) {
            cancelExitTimeout(context)
            DriveSafeLog.call("VehicleDetection.scheduleExitTimeout", "manual — skip")
            return
        }
        val minutes = DrivePrefs.exitTimeoutMinutes(context).coerceAtLeast(1)
        val triggerAt = System.currentTimeMillis() + minutes * 60_000L
        DrivePrefs.setPendingExitDisableAt(context, triggerAt)

        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = exitTimeoutPendingIntent(context)
        val elapsed = SystemClock.elapsedRealtime() + minutes * 60_000L
        DriveSafeLog.call("VehicleDetection.scheduleExitTimeout", "minutes=$minutes")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            alarm.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, elapsed, pi)
        } else {
            @Suppress("DEPRECATION")
            alarm.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, elapsed, pi)
        }
    }

    private fun cancelExitTimeout(context: Context) {
        DrivePrefs.setPendingExitDisableAt(context, 0L)
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        alarm.cancel(exitTimeoutPendingIntent(context))
        DriveSafeLog.call("VehicleDetection.cancelExitTimeout")
    }

    private fun enableDriveMode(context: Context, speak: Boolean, reason: String) {
        DriveSafeLog.call("VehicleDetection.enableDriveMode", reason)
        // Start the media FGS while the user action / visible UI can still grant WIU,
        // then bind the listener and speak through the already-running service.
        DriveModeSpeechService.start(context)
        NotificationReaderService.ensureBound(context)
        Speech.setDriveMode(context, true)
        if (speak) {
            DriveModeSpeechService.speak(context, "Drive mode enabled.")
        }
    }

    private fun disableDriveMode(context: Context, speak: Boolean, reason: String) {
        DriveSafeLog.call("VehicleDetection.disableDriveMode", reason)
        Speech.setDriveMode(context, false)
        DriveModeSpeechService.stop(context)
        if (speak) {
            Speech.ensure(context) {
                Speech.speak("Drive mode disabled.")
            }
            mainHandler.postDelayed({ Speech.shutdown() }, 1500)
        } else {
            Speech.shutdown()
        }
    }

    private fun notifyStateChanged(context: Context) {
        context.sendBroadcast(Intent(ACTION_STATE_CHANGED).setPackage(context.packageName))
    }

    private fun transitionPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, VehicleTransitionReceiver::class.java)
        return PendingIntent.getBroadcast(
            context,
            TRANSITION_REQUEST,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
    }

    private fun exitTimeoutPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, ExitTimeoutReceiver::class.java)
        return PendingIntent.getBroadcast(
            context,
            EXIT_ALARM_REQUEST,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
