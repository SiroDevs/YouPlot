package com.you.plot.feature.tracker.view.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.you.plot.core.domain.entity.BeaconSetupPreferences
import com.you.plot.feature.tracker.R
import com.you.plot.core.ui.R as CoreUiR
import com.you.plot.core.ui.beacon.BeaconSetupDialog

// Shows start controls and deliberate live-sharing setup before an activity begins.
@Composable
fun TrackerReadyPane(
    allPermissionsGranted: Boolean,
    needsRuntimePermissions: Boolean,
    beaconSetupPreferences: BeaconSetupPreferences,
    onSaveBeaconSetupPreferences: (BeaconSetupPreferences) -> Unit,
    onStart: (BeaconSetupPreferences?) -> Unit,
    onRequestPermissions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var shareWhenStarted by rememberSaveable { mutableStateOf(false) }
    var showSetup by rememberSaveable { mutableStateOf(false) }

    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.fillMaxWidth(0.86f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.tracker_ready_title), style = MaterialTheme.typography.headlineMedium)
            if (!allPermissionsGranted) {
                Text(
                    stringResource(R.string.tracker_waiting_for_permissions),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (needsRuntimePermissions) {
                TrackerPermissionRequestButton(onRequestPermissions)
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(3.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.beacon_start_with_activity),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Switch(
                            checked = shareWhenStarted,
                            onCheckedChange = { enabled ->
                                shareWhenStarted = enabled
                                if (enabled && beaconSetupPreferences.alias.isBlank()) showSetup = true
                            },
                        )
                    }
                    if (shareWhenStarted) {
                        Text(
                            stringResource(R.string.beacon_prestart_link_preview),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            stringResource(R.string.beacon_prestart_privacy_summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(onClick = { showSetup = true }) {
                            Text(stringResource(R.string.beacon_configure_before_sharing))
                        }
                    }
                }
            }
            if (shareWhenStarted && beaconSetupPreferences.alias.isBlank()) {
                Text(
                    stringResource(R.string.beacon_alias_required_before_start),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Button(
                onClick = { onStart(beaconSetupPreferences.takeIf { shareWhenStarted }) },
                modifier = Modifier.fillMaxWidth(0.75f),
                enabled = allPermissionsGranted && (!shareWhenStarted || beaconSetupPreferences.alias.isNotBlank()),
            ) {
                Icon(Icons.Default.PlayArrow, null)
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(
                        if (shareWhenStarted) R.string.beacon_start_live_activity
                        else R.string.tracker_start_activity,
                    ),
                )
            }
        }
    }

    if (showSetup) {
        BeaconSetupDialog(
            initialPreferences = beaconSetupPreferences,
            isLoading = false,
            confirmLabel = CoreUiR.string.beacon_form_use_options,
            onDismiss = { showSetup = false },
            onConfirm = { preferences ->
                onSaveBeaconSetupPreferences(preferences)
                showSetup = false
            },
        )
    }
}
