package com.you.plot.feature.tracker.view.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.you.plot.core.domain.entity.BeaconPublishStatus
import com.you.plot.core.domain.entity.BeaconChatMode
import com.you.plot.feature.tracker.R
import com.you.plot.feature.tracker.utils.TrackerBeaconUiState

// Shows opt-in sharing controls and the broadcaster's current link status.
@Composable
fun BeaconSharingControls(
    beacon: TrackerBeaconUiState?,
    isLoading: Boolean,
    onCreate: (String, Int, Boolean, BeaconChatMode) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onEnd: () -> Unit,
    onResetLink: () -> Unit,
    onShare: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showSetup by rememberSaveable { mutableStateOf(false) }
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
                if (!beacon.showSpeed) {
                    Text(stringResource(R.string.beacon_speed_hidden))
                }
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
                TextButton(onClick = onEnd, enabled = !isLoading) {
                    Text(stringResource(R.string.beacon_stop_sharing))
                }
            }
        }
    }

    if (showSetup) {
        BeaconSetupDialog(
            isLoading = isLoading,
            onDismiss = { showSetup = false },
            onCreate = { alias, delaySeconds, showSpeed, chatMode ->
                showSetup = false
                onCreate(alias, delaySeconds, showSpeed, chatMode)
            },
        )
    }
}

// Collects the broadcaster's alias and privacy options before beacon creation.
@Composable
private fun BeaconSetupDialog(
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onCreate: (String, Int, Boolean, BeaconChatMode) -> Unit,
) {
    var alias by rememberSaveable { mutableStateOf("") }
    var delaySeconds by rememberSaveable { mutableStateOf(DEFAULT_DELAY_SECONDS) }
    var showSpeed by rememberSaveable { mutableStateOf(true) }
    var showDelayOptions by remember { mutableStateOf(false) }
    var chatMode by rememberSaveable { mutableStateOf(BeaconChatMode.VIEWERS) }
    var showChatModes by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.beacon_setup_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.beacon_setup_description))
                OutlinedTextField(
                    value = alias,
                    onValueChange = { value -> if (value.length <= MAX_ALIAS_LENGTH) alias = value },
                    label = { Text(stringResource(R.string.beacon_alias_label)) },
                    singleLine = true,
                )
                Text(stringResource(R.string.beacon_delay_label))
                Button(onClick = { showDelayOptions = true }) {
                    Text(stringResource(delayOptionLabel(delaySeconds)))
                }
                DropdownMenu(
                    expanded = showDelayOptions,
                    onDismissRequest = { showDelayOptions = false },
                ) {
                    DELAY_OPTIONS.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(stringResource(delayOptionLabel(option))) },
                            onClick = {
                                delaySeconds = option
                                showDelayOptions = false
                            },
                        )
                    }
                }
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(stringResource(R.string.beacon_show_speed), Modifier.weight(1f))
                    Switch(checked = showSpeed, onCheckedChange = { enabled -> showSpeed = enabled })
                }
                Text(stringResource(R.string.beacon_chat_mode_label))
                Button(onClick = { showChatModes = true }) {
                    Text(stringResource(chatModeLabel(chatMode)))
                }
                DropdownMenu(expanded = showChatModes, onDismissRequest = { showChatModes = false }) {
                    BeaconChatMode.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(stringResource(chatModeLabel(option))) },
                            onClick = { chatMode = option; showChatModes = false },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onCreate(alias.trim(), delaySeconds, showSpeed, chatMode) },
                enabled = alias.isNotBlank() && !isLoading,
            ) {
                Text(stringResource(R.string.beacon_create_link))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isLoading) {
                Text(stringResource(R.string.beacon_cancel))
            }
        },
    )
}

// Maps a supported delay value to its localized label.
private fun delayOptionLabel(delaySeconds: Int): Int = when (delaySeconds) {
    60 -> R.string.beacon_delay_one_minute
    300 -> R.string.beacon_delay_five_minutes
    900 -> R.string.beacon_delay_fifteen_minutes
    else -> R.string.beacon_delay_none
}

private fun chatModeLabel(mode: BeaconChatMode): Int = when (mode) {
    BeaconChatMode.OFF -> R.string.beacon_chat_off
    BeaconChatMode.OWNER_ONLY -> R.string.beacon_chat_owner_only
    BeaconChatMode.VIEWERS -> R.string.beacon_chat_viewers
}

private const val MAX_ALIAS_LENGTH = 32
private const val SECONDS_PER_MINUTE = 60
private const val DEFAULT_DELAY_SECONDS = 0
private val DELAY_OPTIONS = listOf(0, 60, 300, 900)
