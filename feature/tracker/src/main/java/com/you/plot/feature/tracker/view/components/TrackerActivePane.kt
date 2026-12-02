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
import com.you.plot.core.domain.entity.BeaconChatMessage
import com.you.plot.core.domain.entity.BeaconChatMode
import com.you.plot.core.domain.entity.BeaconSetupPreferences
import com.you.plot.core.domain.entity.BeaconMediaItem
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
    beaconSetupPreferences: BeaconSetupPreferences,
    onSaveBeaconSetupPreferences: (BeaconSetupPreferences) -> Unit,
    onCreateBeacon: (BeaconSetupPreferences) -> Unit,
    onSetBeaconState: (BeaconPublishStatus) -> Unit,
    onEndBeacon: (Int) -> Unit,
    onResetBeaconLink: () -> Unit,
    onShareBeacon: (String) -> Unit,
    beaconChatMessages: List<BeaconChatMessage>,
    isBeaconChatLoading: Boolean,
    beaconChatError: String?,
    onRefreshBeaconChat: () -> Unit,
    onSendBeaconChatMessage: (String) -> Unit,
    onModerateBeaconChat: (String, String) -> Unit,
    onSetBeaconChatMode: (BeaconChatMode) -> Unit,
    beaconMedia: List<BeaconMediaItem>,
    isBeaconMediaLoading: Boolean,
    isBeaconMediaUploading: Boolean,
    isBeaconGalleryVisibilityUpdating: Boolean,
    beaconMediaError: String?,
    onPickBeaconPhoto: () -> Unit,
    onTakeBeaconPhoto: () -> Unit,
    onRefreshBeaconMedia: () -> Unit,
    onDeleteBeaconMedia: (String) -> Unit,
    onSetBeaconGalleryVisibility: (Boolean) -> Unit,
    needsRuntimePermissions: Boolean,
    onRequestPermissions: () -> Unit,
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
        if (needsRuntimePermissions) TrackerPermissionRequestButton(onRequestPermissions)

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

        BatteryReliabilityGuide()

        BeaconSharingControls(
            beacon = beacon,
            setupPreferences = beaconSetupPreferences,
            isLoading = isBeaconActionLoading,
            onSavePreferences = onSaveBeaconSetupPreferences,
            onCreate = onCreateBeacon,
            onPause = { onSetBeaconState(BeaconPublishStatus.PAUSED) },
            onResume = { onSetBeaconState(BeaconPublishStatus.LIVE) },
            onEnd = onEndBeacon,
            onResetLink = onResetBeaconLink,
            onShare = onShareBeacon,
        )

        beacon?.let { currentBeacon ->
            BeaconOwnerChatControls(
                beacon = currentBeacon,
                messages = beaconChatMessages,
                isLoading = isBeaconChatLoading,
                error = beaconChatError,
                onRefresh = onRefreshBeaconChat,
                onSend = onSendBeaconChatMessage,
                onModerate = onModerateBeaconChat,
                onSetMode = onSetBeaconChatMode,
            )
            BeaconOwnerGalleryControls(
                beacon = currentBeacon,
                media = beaconMedia,
                isLoading = isBeaconMediaLoading,
                isUploading = isBeaconMediaUploading,
                isVisibilityUpdating = isBeaconGalleryVisibilityUpdating,
                error = beaconMediaError,
                onPickPhoto = onPickBeaconPhoto,
                onTakePhoto = onTakeBeaconPhoto,
                onRefresh = onRefreshBeaconMedia,
                onDelete = onDeleteBeaconMedia,
                onSetVisibility = onSetBeaconGalleryVisibility,
            )
        }

        Spacer(Modifier.height(24.dp))
    }
}
