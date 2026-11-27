package com.you.plot.feature.startpoint.form.view.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.you.plot.feature.startpoint.R

// Edits whether a saved location protects nearby coordinates from sharing.
@Composable
fun PrivacyZoneSettings(
    isEnabled: Boolean,
    radiusMeters: Int,
    onEnabledChange: (Boolean) -> Unit,
    onRadiusChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.privacy_zone_title),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        stringResource(R.string.privacy_zone_description),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(checked = isEnabled, onCheckedChange = onEnabledChange)
            }
            if (isEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(stringResource(R.string.privacy_zone_radius))
                    Text(stringResource(R.string.privacy_zone_radius_value, radiusMeters))
                }
                Slider(
                    value = radiusMeters.toFloat(),
                    onValueChange = { radius -> onRadiusChange(radius.toInt()) },
                    valueRange = MIN_RADIUS_METERS.toFloat()..MAX_RADIUS_METERS.toFloat(),
                    steps = RADIUS_SLIDER_STEPS,
                )
            }
        }
    }
}

private const val MIN_RADIUS_METERS = 100
private const val MAX_RADIUS_METERS = 2_000
private const val RADIUS_SLIDER_STEPS = 18
