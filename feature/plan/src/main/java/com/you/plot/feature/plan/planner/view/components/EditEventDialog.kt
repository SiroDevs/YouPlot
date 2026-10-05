package com.you.plot.feature.plan.planner.view.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.you.plot.core.domain.entity.Event
import com.you.plot.core.domain.schedule.EventEdit
import java.util.Calendar

/**
 * Quick edit for one scheduled event. Changing the distance recalculates the time (and the
 * other way round); later events on the same day shift if this one now ends earlier or later.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditEventDialog(
    event: Event,
    onDismiss: () -> Unit,
    onSave: (EventEdit) -> Unit,
    onRemove: () -> Unit,
) {
    val original = remember(event.id) {
        Calendar.getInstance().apply { timeInMillis = event.plannedTime }
    }
    val originalHour = original.get(Calendar.HOUR_OF_DAY)
    val originalMinute = original.get(Calendar.MINUTE)

    var name by remember(event.id) { mutableStateOf(event.name) }
    var kmText by remember(event.id) { mutableStateOf("%.1f".format(event.distCovered)) }
    var durationText by remember(event.id) { mutableStateOf(event.duration.toString()) }
    val timeState = rememberTimePickerState(
        initialHour = originalHour,
        initialMinute = originalMinute,
        is24Hour = true,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit event") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text("Time", style = MaterialTheme.typography.labelMedium)
                TimeInput(state = timeState)

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = kmText,
                        onValueChange = { raw ->
                            val v = raw.replace(',', '.')
                            if (v.length <= 7 && v.all { it.isDigit() || it == '.' } && v.count { it == '.' } <= 1) kmText = v
                        },
                        label = { Text("Distance (km)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = durationText,
                        onValueChange = { v -> if (v.length <= 3 && v.all { it.isDigit() }) durationText = v },
                        label = { Text("Stop (min)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }

                Text(
                    "Change the distance and the time follows, or the other way round. " +
                        "Later events move with it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                TextButton(onClick = onRemove) {
                    Text("Remove this event", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val timeUnchanged = timeState.hour == originalHour && timeState.minute == originalMinute
                val newTime = if (timeUnchanged) event.plannedTime else {
                    (original.clone() as Calendar).apply {
                        set(Calendar.HOUR_OF_DAY, timeState.hour)
                        set(Calendar.MINUTE, timeState.minute)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }.timeInMillis
                }
                onSave(
                    EventEdit(
                        name = name,
                        plannedTime = newTime,
                        distCovered = kmText.toDoubleOrNull() ?: event.distCovered,
                        durationMin = durationText.toIntOrNull() ?: event.duration,
                    )
                )
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
