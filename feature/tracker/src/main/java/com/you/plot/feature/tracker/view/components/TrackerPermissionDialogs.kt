package com.you.plot.feature.tracker.view.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.you.plot.feature.tracker.R

// Explains tracking permissions before opening Android's system prompts.
@Composable
fun TrackerPermissionDialogs(
    showRationale: Boolean,
    locationServicesEnabled: Boolean,
    locationPermissionGranted: Boolean,
    onDismissRationale: () -> Unit,
    onContinuePermissionRequest: () -> Unit,
    onOpenLocationSettings: () -> Unit,
) {
    if (showRationale) {
        AlertDialog(
            onDismissRequest = onDismissRationale,
            title = { Text(stringResource(R.string.tracker_permission_title)) },
            text = { Text(stringResource(R.string.tracker_permission_message)) },
            confirmButton = {
                Button(onClick = {
                    onDismissRationale()
                    onContinuePermissionRequest()
                }) { Text(stringResource(R.string.tracker_permission_continue)) }
            },
            dismissButton = {
                TextButton(onClick = onDismissRationale) {
                    Text(stringResource(R.string.tracker_permission_not_now))
                }
            },
        )
    }

    if (!showRationale && !locationServicesEnabled && locationPermissionGranted) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.tracker_location_services_title)) },
            text = { Text(stringResource(R.string.tracker_location_services_message)) },
            confirmButton = {
                Button(onClick = onOpenLocationSettings) {
                    Text(stringResource(R.string.tracker_location_services_settings))
                }
            },
        )
    }
}

// Shows the explicit permission retry action on tracker screens.
@Composable
fun TrackerPermissionRequestButton(onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(stringResource(R.string.tracker_request_permissions))
    }
}
