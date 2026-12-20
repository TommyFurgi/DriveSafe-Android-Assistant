package com.example.drivesafeassistant

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.example.drivesafeassistant.detection.VehicleDetectionController
import com.example.drivesafeassistant.screens.ui.MainScreen
import com.example.drivesafeassistant.services.DriveModeSpeechService
import com.example.drivesafeassistant.services.NotificationReaderService
import com.example.drivesafeassistant.ui.theme.DriveSafeAssistantTheme
import com.example.drivesafeassistant.utils.DetectedSpeechLang
import com.example.drivesafeassistant.utils.DrivePrefs
import com.example.drivesafeassistant.utils.DriveSafeLog
import com.example.drivesafeassistant.utils.Speech
import com.example.drivesafeassistant.utils.TtsLanguagePreference

class MainActivity : ComponentActivity() {

    private var isTtsReady by mutableStateOf(false)
    private var isDrivingModeActive by mutableStateOf(false)
    private var hasNotificationAccess by mutableStateOf(false)
    private var isListenerConnected by mutableStateOf(false)
    private var autoDetectEnabled by mutableStateOf(true)
    private var cyclingDetectEnabled by mutableStateOf(true)
    private var exitTimeoutMinutes by mutableIntStateOf(DrivePrefs.DEFAULT_EXIT_TIMEOUT_MINUTES)
    private var ttsLanguagePreference by mutableStateOf(TtsLanguagePreference.AUTO)
    private var detectionStatus by mutableStateOf("Listening for car / cycling…")
    private val mainHandler = Handler(Looper.getMainLooper())

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        DriveSafeLog.call("MainActivity.permissions", grants.toString())
        if (grants[Manifest.permission.POST_NOTIFICATIONS] == false) {
            toast("Notification permission is required for prompts and background features.")
        }
        if (autoDetectEnabled && VehicleDetectionController.hasActivityPermission(this)) {
            VehicleDetectionController.start(this)
        }
        refreshStatus()
    }

    private val vehicleStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshStatus()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        refreshStatus()
        DriveSafeLog.call(
            "MainActivity.onCreate",
            "driveMode=$isDrivingModeActive access=$hasNotificationAccess connected=$isListenerConnected"
        )

        Speech.ensure(this) {
            isTtsReady = true
            if (!Speech.isEnglishAvailable && !Speech.isPolishAvailable) {
                toast("Install a TTS voice in system Text-to-speech settings.")
            } else if (!Speech.isPolishAvailable) {
                toast("Polish TTS voice missing — Polish texts may use English voice.")
            }
        }
        isTtsReady = Speech.isReady

        requestRuntimePermissions()

        if (hasNotificationAccess) NotificationReaderService.ensureBound(this)
        if (isDrivingModeActive) DriveModeSpeechService.start(this)
        if (autoDetectEnabled) VehicleDetectionController.start(this)

        setContent {
            DriveSafeAssistantTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    MainScreen(
                        isTtsReady = isTtsReady,
                        isDrivingModeActive = isDrivingModeActive,
                        hasNotificationAccess = hasNotificationAccess,
                        isListenerConnected = isListenerConnected,
                        autoDetectEnabled = autoDetectEnabled,
                        cyclingDetectEnabled = cyclingDetectEnabled,
                        exitTimeoutMinutes = exitTimeoutMinutes,
                        ttsLanguagePreference = ttsLanguagePreference,
                        detectionStatus = detectionStatus,
                        onToggleDriveMode = { active ->
                            DriveSafeLog.call("MainActivity.onToggleDriveMode", "active=$active")
                            if (active && !NotificationReaderService.hasAccess(this)) {
                                toast("Grant notification access so Drive Mode can read alerts.")
                                openNotificationListenerSettings()
                            } else {
                                if (active) NotificationReaderService.ensureBound(this)
                                VehicleDetectionController.onManualToggle(this, active)
                                refreshStatus()
                                scheduleListenerStatusRefresh()
                                val status = if (active) "Drive mode enabled." else "Drive mode disabled."
                                Toast.makeText(this, status, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onToggleAutoDetect = { enabled ->
                            DrivePrefs.setAutoDetectEnabled(this, enabled)
                            autoDetectEnabled = enabled
                            if (enabled) {
                                if (!VehicleDetectionController.hasActivityPermission(this)) {
                                    requestRuntimePermissions()
                                }
                                VehicleDetectionController.start(this)
                            } else {
                                VehicleDetectionController.stop(this)
                            }
                            refreshStatus()
                        },
                        onToggleCyclingDetect = { enabled ->
                            DrivePrefs.setCyclingDetectEnabled(this, enabled)
                            cyclingDetectEnabled = enabled
                            if (autoDetectEnabled) VehicleDetectionController.start(this)
                            refreshStatus()
                        },
                        onExitTimeoutChange = { minutes ->
                            DrivePrefs.setExitTimeoutMinutes(this, minutes)
                            exitTimeoutMinutes = DrivePrefs.exitTimeoutMinutes(this)
                            VehicleDetectionController.onExitTimeoutSettingChanged(this)
                            refreshStatus()
                        },
                        onTtsLanguageChange = { preference ->
                            DrivePrefs.setTtsLanguagePreference(this, preference)
                            ttsLanguagePreference = preference
                        },
                        onRequestNotificationAccess = { openNotificationListenerSettings() },
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(VehicleDetectionController.ACTION_STATE_CHANGED)
        ContextCompat.registerReceiver(
            this,
            vehicleStateReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onStop() {
        runCatching { unregisterReceiver(vehicleStateReceiver) }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        DriveSafeLog.call(
            "MainActivity.onResume",
            "driveMode=$isDrivingModeActive access=$hasNotificationAccess connected=$isListenerConnected"
        )
        if (hasNotificationAccess && !isListenerConnected) {
            NotificationReaderService.ensureBound(this)
            scheduleListenerStatusRefresh()
        }
        if (isDrivingModeActive) DriveModeSpeechService.start(this)
        if (autoDetectEnabled) VehicleDetectionController.start(this)
    }

    private fun requestRuntimePermissions() {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.POST_NOTIFICATIONS
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACTIVITY_RECOGNITION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.ACTIVITY_RECOGNITION
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.BLUETOOTH_CONNECT
        }
        if (needed.isNotEmpty()) requestPermissionLauncher.launch(needed.toTypedArray())
    }

    private fun scheduleListenerStatusRefresh() {
        mainHandler.postDelayed({
            isListenerConnected = NotificationReaderService.isConnected
            DriveSafeLog.call(
                "MainActivity.refreshListenerStatus",
                "connected=$isListenerConnected"
            )
        }, 2000)
    }

    private fun refreshStatus() {
        hasNotificationAccess = NotificationReaderService.hasAccess(this)
        isDrivingModeActive = Speech.isDriveModeOn(this)
        isListenerConnected = NotificationReaderService.isConnected
        isTtsReady = Speech.isReady
        autoDetectEnabled = DrivePrefs.isAutoDetectEnabled(this)
        cyclingDetectEnabled = DrivePrefs.isCyclingDetectEnabled(this)
        exitTimeoutMinutes = DrivePrefs.exitTimeoutMinutes(this)
        ttsLanguagePreference = DrivePrefs.ttsLanguagePreference(this)
        detectionStatus = VehicleDetectionController.statusLabel(this)
    }

    private fun openNotificationListenerSettings() {
        DriveSafeLog.call("MainActivity.openNotificationListenerSettings")
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                ComponentName(this, NotificationReaderService::class.java).flattenToString()
            )
        } else {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        }
        startActivity(intent)
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
}
