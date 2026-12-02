package com.you.plot.core.ui.beacon

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.you.plot.core.domain.entity.BeaconRetentionHours
import com.you.plot.core.ui.R

// Lets the owner choose replay retention or confirm immediate deletion.
@Composable
fun BeaconRetentionDialog(
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    var selectedHours by remember { mutableIntStateOf(BeaconRetentionHours.DEFAULT) }
    var confirmDelete by remember { mutableStateOf(false) }

    if (confirmDelete) {
        AlertDialog(
            shape = RoundedCornerShape(3.dp),
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.beacon_retention_delete_title)) },
            text = { Text(stringResource(R.string.beacon_retention_delete_message)) },
            confirmButton = {
                TextButton(onClick = { onSelect(BeaconRetentionHours.DELETE_NOW) }) {
                    Text(stringResource(R.string.beacon_retention_delete_now), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(stringResource(R.string.beacon_retention_cancel))
                }
            },
        )
    } else {
        AlertDialog(
            shape = RoundedCornerShape(3.dp),
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.beacon_retention_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.beacon_retention_description))
                    BeaconRetentionHours.selectable.forEach { hours ->
                        RetentionOption(
                            hours = hours,
                            selected = selectedHours == hours,
                            onSelect = { selectedHours = hours },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { onSelect(selectedHours) }) {
                    Text(stringResource(R.string.beacon_retention_keep))
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { confirmDelete = true }) {
                        Text(stringResource(R.string.beacon_retention_delete_now), color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.beacon_retention_cancel))
                    }
                }
            },
        )
    }
}

@Composable
private fun RetentionOption(hours: Int, selected: Boolean, onSelect: () -> Unit) {
    val label = when (hours) {
        BeaconRetentionHours.ONE_HOUR -> R.string.beacon_retention_one_hour
        BeaconRetentionHours.ONE_DAY -> R.string.beacon_retention_one_day
        else -> R.string.beacon_retention_seven_days
    }
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onSelect).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Text(stringResource(label))
    }
}
