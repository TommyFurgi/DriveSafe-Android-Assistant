package com.example.drivesafeassistant.screens.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.drivesafeassistant.utils.DrivePrefs
import com.example.drivesafeassistant.utils.TtsLanguagePreference

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainScreen(
    isTtsReady: Boolean,
    isDrivingModeActive: Boolean,
    hasNotificationAccess: Boolean,
    isListenerConnected: Boolean,
    autoDetectEnabled: Boolean,
    exitTimeoutMinutes: Int,
    ttsLanguagePreference: TtsLanguagePreference,
    detectionStatus: String,
    onToggleDriveMode: (Boolean) -> Unit,
    onToggleAutoDetect: (Boolean) -> Unit,
    onExitTimeoutChange: (Int) -> Unit,
    onTtsLanguageChange: (TtsLanguagePreference) -> Unit,
    onRequestNotificationAccess: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Top,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = if (isTtsReady) "TTS Engine: Ready" else "TTS Engine: Loading...",
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Text(
            text = if (hasNotificationAccess) "Notification Access: Granted" else "Notification Access: Required",
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Text(
            text = if (isListenerConnected) "Listener: Connected" else "Listener: Disconnected",
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(bottom = 16.dp)
        )

        if (!hasNotificationAccess) {
            OutlinedButton(
                onClick = onRequestNotificationAccess,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
            ) {
                Text("Grant Notification Access")
            }
        }

        Text(
            text = "Speech language",
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = "Auto detects Polish vs English from notification text and switches the TTS voice.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 8.dp)
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
        ) {
            TtsLanguagePreference.entries.forEach { preference ->
                FilterChip(
                    selected = ttsLanguagePreference == preference,
                    onClick = { onTtsLanguageChange(preference) },
                    label = {
                        Text(
                            when (preference) {
                                TtsLanguagePreference.AUTO -> "Auto"
                                TtsLanguagePreference.ENGLISH -> "English"
                                TtsLanguagePreference.POLISH -> "Polish"
                            }
                        )
                    }
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Drive Mode Active", style = MaterialTheme.typography.titleMedium)
            Switch(checked = isDrivingModeActive, onCheckedChange = onToggleDriveMode)
        }
        Text(
            text = "You can always turn this on or off by hand.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 16.dp)
        )

        HorizontalDivider()
        Spacer(Modifier.height(16.dp))

        Text(
            text = "Automatic car detection",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = detectionStatus,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 12.dp)
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Ask when a car is detected", style = MaterialTheme.typography.bodyLarge)
                Text(
                    text = "Shows a notification with Enable / Not now when car Bluetooth, car mode, or driving is detected.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = autoDetectEnabled, onCheckedChange = onToggleAutoDetect)
        }

        Spacer(Modifier.height(16.dp))
        Text(
            text = "Turn off when not in a car",
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = "After the phone stops detecting a car, Drive Mode turns off after this delay — even if you turned it on manually. Manual means you always switch it off yourself.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 8.dp)
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            FilterChip(
                selected = exitTimeoutMinutes == DrivePrefs.EXIT_TIMEOUT_MANUAL,
                onClick = { onExitTimeoutChange(DrivePrefs.EXIT_TIMEOUT_MANUAL) },
                label = { Text("Manual") }
            )
            DrivePrefs.EXIT_TIMEOUT_MINUTE_OPTIONS.forEach { minutes ->
                FilterChip(
                    selected = exitTimeoutMinutes == minutes,
                    onClick = { onExitTimeoutChange(minutes) },
                    label = { Text("${minutes} min") }
                )
            }
        }
    }
}
