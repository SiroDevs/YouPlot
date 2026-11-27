package com.you.plot.feature.settings.view.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.you.plot.core.common.entity.SportType
import com.you.plot.feature.settings.R
import com.you.plot.feature.settings.utils.SportSpeedLimits
import com.you.plot.feature.settings.view.screen.speedToPaceStr
import com.you.plot.feature.settings.view.screen.sportLabel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeedLimitDialog(
    sport: SportType,
    limits: SportSpeedLimits,
    usePace: Boolean,
    onDismiss: () -> Unit,
    onSave: (Float, Float) -> Unit,
) {
    var range by remember { mutableStateOf(limits.minSpeed..limits.maxSpeed) }
    val absMax = when (sport) {
        SportType.RUNNING -> 35f
        SportType.CYCLING -> 100f
        SportType.HIKING -> 15f
        SportType.WALKING -> 15f
    }
    val absMin = 0.5f

    AlertDialog(
        shape = RoundedCornerShape(3.dp),
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_speed_limit_dialog_title, stringResource(sportLabel(sport)))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val minLabel = if (usePace) speedToPaceStr(range.start)
                else stringResource(R.string.settings_speed_kmh, range.start)
                val maxLabel = if (usePace) speedToPaceStr(range.endInclusive)
                else stringResource(R.string.settings_speed_kmh, range.endInclusive)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        stringResource(R.string.settings_min_value, minLabel),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        stringResource(R.string.settings_max_value, maxLabel),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                    )
                }
                RangeSlider(
                    value = range,
                    onValueChange = { range = it },
                    valueRange = absMin..absMax,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (usePace) {
                    Text(
                        stringResource(R.string.settings_pace_help),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // Miles equivalent
                val minMi = range.start * 0.621371f
                val maxMi = range.endInclusive * 0.621371f
                Text(
                    stringResource(R.string.settings_miles_range, minMi, maxMi),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(range.start, range.endInclusive) }) { Text(stringResource(R.string.settings_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) } },
    )
}
