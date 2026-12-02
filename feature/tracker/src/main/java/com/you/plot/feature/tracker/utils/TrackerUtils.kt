package com.you.plot.feature.tracker.utils

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.you.plot.core.domain.entity.ActivityActivity
import com.you.plot.core.domain.entity.BeaconPublishStatus
import com.you.plot.core.domain.entity.BeaconChatMessage
import com.you.plot.core.domain.entity.BeaconChatMode
import com.you.plot.core.domain.entity.BeaconMediaItem
import com.you.plot.core.domain.entity.BeaconSetupPreferences
import com.you.plot.core.domain.entity.WaypointProgress

// Holds the non-secret link and sharing state shown during tracking.
data class TrackerBeaconUiState(
    val status: String,
    val shareUrl: String?,
    val showSpeed: Boolean,
    val delaySeconds: Int,
    val chatMode: BeaconChatMode,
    val galleryEnabled: Boolean,
) {
    val publishStatus: BeaconPublishStatus?
        get() = when (status) {
            BeaconPublishStatus.LIVE.value -> BeaconPublishStatus.LIVE
            BeaconPublishStatus.PAUSED.value -> BeaconPublishStatus.PAUSED
            else -> null
        }
}

data class TrackerUiState(
    val activity: ActivityActivity? = null,
    val beacon: TrackerBeaconUiState? = null,
    val beaconSetupPreferences: BeaconSetupPreferences = BeaconSetupPreferences(),
    val isBeaconActionLoading: Boolean = false,
    val beaconChatMessages: List<BeaconChatMessage> = emptyList(),
    val isBeaconChatLoading: Boolean = false,
    val beaconChatError: String? = null,
    val beaconMedia: List<BeaconMediaItem> = emptyList(),
    val isBeaconMediaLoading: Boolean = false,
    val isBeaconMediaUploading: Boolean = false,
    val isBeaconGalleryVisibilityUpdating: Boolean = false,
    val beaconMediaError: String? = null,
    val isLoading: Boolean = true,
    // Permission flow (spec §3.1)
    val locationPermissionGranted: Boolean = false,
    val notificationPermissionGranted: Boolean = false,
    val locationServicesEnabled: Boolean = false,
    val showPermissionRationale: Boolean = false,
    // Stop reminder (spec §3.4) — full-screen flag
    val pendingStopWaypoint: WaypointProgress? = null,
    val showFullScreenStopReminder: Boolean = false,
    // Error
    val error: String? = null,
) {
    val allPermissionsGranted: Boolean
        get() = locationPermissionGranted && notificationPermissionGranted && locationServicesEnabled

    // Convenience shorthands for the UI
    val nextUnreachedWaypoint: WaypointProgress?
        get() = activity?.waypointProgress?.firstOrNull { !it.isReached && !it.wasSkipped }

    val estimatedCompletion: Long?
        get() = activity?.estimatedCompletion
}

fun vibrate(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
        vm.defaultVibrator.vibrate(
            VibrationEffect.createOneShot(600L, VibrationEffect.DEFAULT_AMPLITUDE)
        )
    } else {
        @Suppress("DEPRECATION")
        val v = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        @Suppress("DEPRECATION")
        v.vibrate(600L)
    }
}
