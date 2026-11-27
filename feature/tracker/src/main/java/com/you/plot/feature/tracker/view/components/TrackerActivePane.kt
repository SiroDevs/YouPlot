package com.you.plot.feature.tracker.view.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.you.plot.core.domain.entity.ActivityActivity
import com.you.plot.core.domain.entity.BeaconPublishStatus
import com.you.plot.feature.tracker.utils.TrackerBeaconUiState

// Wires the live map, activity controls, and beacon sharing actions together.
@Composable
fun TrackerActivePane(
    activity: ActivityActivity,
    nextEta: Long?,
    doneEta: Long?,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onFinish: () -> Unit,
    beacon: TrackerBeaconUiState?,
    isBeaconActionLoading: Boolean,
    onCreateBeacon: (String, Int, Boolean) -> Unit,
    onSetBeaconState: (BeaconPublishStatus) -> Unit,
    onEndBeacon: () -> Unit,
    onShareBeacon: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Spacer(Modifier.height(4.dp))

        TrackerMap(
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
                .clip(RoundedCornerShape(3.dp)),
            currentLocation = activity.currentLocation,
            waypoints = activity.waypointProgress,
        )

        TrackerStatsGrid(
            activity = activity,
            nextEta = nextEta,
            doneEta = doneEta,
            modifier = Modifier.fillMaxWidth(),
        )

        TrackerControls(
            status = activity.status,
            onPause = onPause,
            onResume = onResume,
            onFinish = onFinish,
        )

        BeaconSharingControls(
            beacon = beacon,
            isLoading = isBeaconActionLoading,
            onCreate = onCreateBeacon,
            onPause = { onSetBeaconState(BeaconPublishStatus.PAUSED) },
            onResume = { onSetBeaconState(BeaconPublishStatus.LIVE) },
            onEnd = onEndBeacon,
            onShare = onShareBeacon,
        )

        Spacer(Modifier.height(24.dp))
    }
}
