package com.you.plot.core.ui.beacon

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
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
import com.you.plot.core.domain.entity.BeaconChatMode
import com.you.plot.core.domain.entity.BeaconSetupPreferences
import com.you.plot.core.ui.R

// Collects the broadcaster's link settings before confirming them.
@Composable
fun BeaconSetupDialog(
    initialPreferences: BeaconSetupPreferences,
    isLoading: Boolean,
    confirmLabel: Int,
    onDismiss: () -> Unit,
    onConfirm: (BeaconSetupPreferences) -> Unit,
) {
    var alias by rememberSaveable(initialPreferences.alias) { mutableStateOf(initialPreferences.alias) }
    var delaySeconds by rememberSaveable(initialPreferences.delaySeconds) {
        mutableStateOf(initialPreferences.delaySeconds.takeIf { it in DELAY_OPTIONS } ?: 0)
    }
    var showSpeed by rememberSaveable(initialPreferences.showSpeed) { mutableStateOf(initialPreferences.showSpeed) }
    var expiresInHours by rememberSaveable(initialPreferences.expiresInHours) {
        mutableStateOf(initialPreferences.expiresInHours.takeIf { it in EXPIRY_OPTIONS } ?: 24)
    }
    var chatMode by rememberSaveable(initialPreferences.chatMode.value) {
        mutableStateOf(initialPreferences.chatMode.value)
    }
    var showDelayOptions by remember { mutableStateOf(false) }
    var showExpiryOptions by remember { mutableStateOf(false) }
    var showChatModes by remember { mutableStateOf(false) }
    val selectedChatMode = BeaconChatMode.entries.firstOrNull { it.value == chatMode } ?: BeaconChatMode.VIEWERS

    AlertDialog(
        shape = RoundedCornerShape(3.dp),
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.beacon_form_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.beacon_form_description))
                OutlinedTextField(
                    value = alias,
                    onValueChange = { value -> alias = value.take(MAX_ALIAS_LENGTH) },
                    label = { Text(stringResource(R.string.beacon_form_alias_label)) },
                    singleLine = true,
                )
                Text(stringResource(R.string.beacon_form_delay_label))
                Button(onClick = { showDelayOptions = true }) {
                    Text(stringResource(delayOptionLabel(delaySeconds)))
                }
                DropdownMenu(expanded = showDelayOptions, onDismissRequest = { showDelayOptions = false }) {
                    DELAY_OPTIONS.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(stringResource(delayOptionLabel(option))) },
                            onClick = { delaySeconds = option; showDelayOptions = false },
                        )
                    }
                }
                Text(stringResource(R.string.beacon_form_expiry_label))
                Button(onClick = { showExpiryOptions = true }) {
                    Text(stringResource(expiryOptionLabel(expiresInHours)))
                }
                DropdownMenu(expanded = showExpiryOptions, onDismissRequest = { showExpiryOptions = false }) {
                    EXPIRY_OPTIONS.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(stringResource(expiryOptionLabel(option))) },
                            onClick = { expiresInHours = option; showExpiryOptions = false },
                        )
                    }
                }
                Row {
                    Text(stringResource(R.string.beacon_form_show_speed), Modifier.weight(1f))
                    Switch(checked = showSpeed, onCheckedChange = { showSpeed = it })
                }
                Text(stringResource(R.string.beacon_form_chat_mode_label))
                Button(onClick = { showChatModes = true }) {
                    Text(stringResource(chatModeLabel(selectedChatMode)))
                }
                DropdownMenu(expanded = showChatModes, onDismissRequest = { showChatModes = false }) {
                    BeaconChatMode.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(stringResource(chatModeLabel(option))) },
                            onClick = { chatMode = option.value; showChatModes = false },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val preferences = BeaconSetupPreferences(
                        alias = alias.trim(),
                        delaySeconds = delaySeconds,
                        showSpeed = showSpeed,
                        expiresInHours = expiresInHours,
                        chatMode = selectedChatMode,
                    )
                    onConfirm(preferences)
                },
                enabled = alias.isNotBlank() && !isLoading,
            ) { Text(stringResource(confirmLabel)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isLoading) {
                Text(stringResource(R.string.beacon_form_cancel))
            }
        },
    )
}

private fun delayOptionLabel(delaySeconds: Int): Int = when (delaySeconds) {
    60 -> R.string.beacon_form_delay_one_minute
    300 -> R.string.beacon_form_delay_five_minutes
    900 -> R.string.beacon_form_delay_fifteen_minutes
    else -> R.string.beacon_form_delay_none
}

private fun expiryOptionLabel(hours: Int): Int = when (hours) {
    1 -> R.string.beacon_form_expiry_one_hour
    6 -> R.string.beacon_form_expiry_six_hours
    12 -> R.string.beacon_form_expiry_twelve_hours
    72 -> R.string.beacon_form_expiry_three_days
    168 -> R.string.beacon_form_expiry_seven_days
    else -> R.string.beacon_form_expiry_one_day
}

private fun chatModeLabel(mode: BeaconChatMode): Int = when (mode) {
    BeaconChatMode.OFF -> R.string.beacon_form_chat_off
    BeaconChatMode.OWNER_ONLY -> R.string.beacon_form_chat_owner_only
    BeaconChatMode.VIEWERS -> R.string.beacon_form_chat_viewers
}

private const val MAX_ALIAS_LENGTH = 32
private val DELAY_OPTIONS = listOf(0, 60, 300, 900)
private val EXPIRY_OPTIONS = listOf(1, 6, 12, 24, 72, 168)
