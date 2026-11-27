package com.you.plot.feature.tracker.view.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.you.plot.feature.tracker.R

// Explains optional battery settings that may help long-running activities.
@Composable
fun BatteryReliabilityGuide(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var showGuide by remember { mutableStateOf(false) }

    OutlinedCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(3.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                stringResource(R.string.tracking_reliability_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                stringResource(R.string.tracking_reliability_summary),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
            TextButton(onClick = { showGuide = true }) {
                Text(stringResource(R.string.tracking_reliability_open_guide))
            }
        }
    }

    if (showGuide) {
        ReliabilitySettingsDialog(
            context = context,
            onDismiss = { showGuide = false },
        )
    }
}

// Shows background-tracking guidance and safe system settings links.
@Composable
private fun ReliabilitySettingsDialog(context: Context, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tracking_reliability_dialog_title)) },
        text = {
            Column {
                Text(stringResource(R.string.tracking_reliability_dialog_message))
                TextButton(onClick = {
                    openBatteryOptimizationSettings(context)
                    onDismiss()
                }) {
                    Text(stringResource(R.string.tracking_reliability_battery_settings))
                }
                TextButton(onClick = {
                    openAppInfoSettings(context)
                    onDismiss()
                }) {
                    Text(stringResource(R.string.tracking_reliability_app_info))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.tracking_reliability_done))
            }
        },
    )
}

// Opens battery optimization controls with an app settings fallback.
private fun openBatteryOptimizationSettings(context: Context) {
    val batteryIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    val fallbackIntent = appInfoIntent(context)
    launchSettings(context, batteryIntent, fallbackIntent)
}

// Opens YouPlot's application details page.
private fun openAppInfoSettings(context: Context) {
    launchSettings(context, appInfoIntent(context), Intent(Settings.ACTION_SETTINGS))
}

// Starts a settings page and falls back when the device has no matching activity.
private fun launchSettings(context: Context, intent: Intent, fallback: Intent) {
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        context.startActivity(fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

// Targets this app's details page in system settings.
private fun appInfoIntent(context: Context) = Intent(
    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
    Uri.fromParts(PACKAGE_SCHEME, context.packageName, null),
)

private const val PACKAGE_SCHEME = "package"
