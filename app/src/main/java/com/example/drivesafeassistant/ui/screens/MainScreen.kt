package com.example.drivesafeassistant.screens.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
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
    cyclingDetectEnabled: Boolean,
    exitTimeoutMinutes: Int,
    ttsLanguagePreference: TtsLanguagePreference,
    detectionStatus: String,
    onToggleDriveMode: (Boolean) -> Unit,
    onToggleAutoDetect: (Boolean) -> Unit,
    onToggleCyclingDetect: (Boolean) -> Unit,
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

        LabeledHelpRow(
            title = "Speech language",
            help = "Auto detects Polish vs English from notification text and switches the TTS voice.",
            titleStyle = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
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
            LabeledHelpRow(
                title = "Drive Mode Active",
                help = "Reads new notifications aloud. You can always turn this on or off by hand — for driving, cycling, or testing.",
                titleStyle = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).padding(end = 12.dp)
            )
            Switch(checked = isDrivingModeActive, onCheckedChange = onToggleDriveMode)
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

        Text(
            text = "Automatic car & cycling detection",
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
            LabeledHelpRow(
                title = "Ask when driving is detected",
                help = "On new Bluetooth audio devices asks Always / Enable / Never. Also prompts for car mode, driving, or cycling. Drive Mode is the same for car and bike.",
                titleStyle = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f).padding(end = 12.dp)
            )
            Switch(checked = autoDetectEnabled, onCheckedChange = onToggleAutoDetect)
        }

        Spacer(Modifier.height(16.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            LabeledHelpRow(
                title = "Also detect cycling",
                help = "Uses Activity Recognition. When a ride starts, the app asks to enable the same Drive Mode used in a car, then reads notifications aloud.",
                titleStyle = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f).padding(end = 12.dp)
            )
            Switch(
                checked = cyclingDetectEnabled,
                onCheckedChange = onToggleCyclingDetect,
                enabled = autoDetectEnabled
            )
        }

        Spacer(Modifier.height(16.dp))
        LabeledHelpRow(
            title = "Turn off when not driving or cycling",
            help = "After the phone stops detecting a car or a bike ride, Drive Mode turns off after this delay — even if you turned it on manually. Manual means you always switch it off yourself.",
            titleStyle = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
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

@Composable
private fun LabeledHelpRow(
    title: String,
    help: String,
    titleStyle: androidx.compose.ui.text.TextStyle,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = titleStyle,
                modifier = Modifier.weight(1f, fill = false)
            )
            Text(
                text = "ⓘ",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .size(28.dp)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .padding(4.dp)
            )
        }
        if (expanded) {
            Text(
                text = help,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
            )
        }
    }
}
