package com.you.plot.feature.tracker.view.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.you.plot.feature.tracker.R

// Confirms link rotation because existing viewers will lose access immediately.
@Composable
fun BeaconResetLinkControl(isLoading: Boolean, onReset: () -> Unit) {
    var showConfirmation by rememberSaveable { mutableStateOf(false) }

    OutlinedButton(onClick = { showConfirmation = true }, enabled = !isLoading) {
        Text(stringResource(R.string.beacon_reset_link))
    }

    if (showConfirmation) {
        AlertDialog(
            onDismissRequest = { showConfirmation = false },
            shape = RoundedCornerShape(3.dp),
            title = { Text(stringResource(R.string.beacon_reset_link_title)) },
            text = { Text(stringResource(R.string.beacon_reset_link_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showConfirmation = false
                    onReset()
                }, enabled = !isLoading) {
                    Text(stringResource(R.string.beacon_reset_link_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmation = false }, enabled = !isLoading) {
                    Text(stringResource(R.string.beacon_cancel))
                }
            },
        )
    }
}
