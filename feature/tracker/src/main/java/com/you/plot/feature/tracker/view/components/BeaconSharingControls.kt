package com.you.plot.feature.tracker.view.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.you.plot.core.domain.entity.BeaconChatMode
import com.you.plot.core.domain.entity.BeaconPublishStatus
import com.you.plot.core.domain.entity.BeaconSetupPreferences
import com.you.plot.feature.tracker.R
import com.you.plot.core.ui.R as CoreUiR
import com.you.plot.core.ui.beacon.BeaconSetupDialog
import com.you.plot.core.ui.beacon.BeaconRetentionDialog
import com.you.plot.feature.tracker.utils.TrackerBeaconUiState

// Shows opt-in sharing controls and the broadcaster's current link status.
@Composable
fun BeaconSharingControls(
    beacon: TrackerBeaconUiState?,
    setupPreferences: BeaconSetupPreferences,
    isLoading: Boolean,
    onSavePreferences: (BeaconSetupPreferences) -> Unit,
    onCreate: (BeaconSetupPreferences) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onEnd: (Int) -> Unit,
    onResetLink: () -> Unit,
    onShare: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showSetup by rememberSaveable { mutableStateOf(false) }
    var showRetention by rememberSaveable { mutableStateOf(false) }
    val publishStatus = beacon?.publishStatus

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(3.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (publishStatus == null) {
                Text(stringResource(R.string.beacon_not_sharing), style = MaterialTheme.typography.titleSmall)
                Button(onClick = { showSetup = true }, enabled = !isLoading) {
                    Text(stringResource(R.string.beacon_go_live))
                }
            } else {
                Text(
                    stringResource(
                        if (publishStatus == BeaconPublishStatus.LIVE) R.string.beacon_live_title
                        else R.string.beacon_paused_title,
                    ),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    stringResource(
                        if (publishStatus == BeaconPublishStatus.LIVE) R.string.beacon_live_description
                        else R.string.beacon_paused_description,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                beacon.delaySeconds.takeIf { it > 0 }?.let { delaySeconds ->
                    Text(stringResource(R.string.beacon_delay_status, delaySeconds / SECONDS_PER_MINUTE))
                }
                Text(stringResource(chatModeLabel(beacon.chatMode)))
                if (!beacon.showSpeed) Text(stringResource(R.string.beacon_speed_hidden))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    beacon.shareUrl?.let { shareUrl ->
                        OutlinedButton(onClick = { onShare(shareUrl) }, enabled = !isLoading) {
                            Text(stringResource(R.string.beacon_share_link))
                        }
                    }
                    if (publishStatus == BeaconPublishStatus.LIVE) {
                        OutlinedButton(onClick = onPause, enabled = !isLoading) {
                            Text(stringResource(R.string.beacon_pause_sharing))
                        }
                    } else {
                        Button(onClick = onResume, enabled = !isLoading) {
                            Text(stringResource(R.string.beacon_resume_sharing))
                        }
                    }
                }
                BeaconResetLinkControl(isLoading = isLoading, onReset = onResetLink)
                TextButton(onClick = { showRetention = true }, enabled = !isLoading) {
                    Text(stringResource(R.string.beacon_stop_sharing))
                }
            }
        }
    }

    if (showSetup) {
        BeaconSetupDialog(
            initialPreferences = setupPreferences,
            isLoading = isLoading,
            confirmLabel = CoreUiR.string.beacon_form_create_link,
            onDismiss = { showSetup = false },
            onConfirm = { preferences ->
                showSetup = false
                onSavePreferences(preferences)
                onCreate(preferences)
            },
        )
    }

    if (showRetention) {
        BeaconRetentionDialog(
            onDismiss = { showRetention = false },
            onSelect = { retentionHours ->
                showRetention = false
                onEnd(retentionHours)
            },
        )
    }
}

private fun chatModeLabel(mode: BeaconChatMode): Int = when (mode) {
    BeaconChatMode.OFF -> R.string.beacon_chat_off
    BeaconChatMode.OWNER_ONLY -> R.string.beacon_chat_owner_only
    BeaconChatMode.MEMBERS -> R.string.beacon_chat_viewers
}

private const val SECONDS_PER_MINUTE = 60
