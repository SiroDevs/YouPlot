package com.you.plot.core.domain.usecase.tracker

import com.you.plot.core.domain.entity.BeaconCreateRequest
import com.you.plot.core.domain.entity.BeaconCredentials
import com.you.plot.core.domain.entity.BeaconDashboardItem
import com.you.plot.core.domain.entity.BeaconPublishStatus
import com.you.plot.core.domain.entity.BeaconStats
import com.you.plot.core.domain.entity.BeaconRetentionHours
import com.you.plot.core.domain.repos.BeaconLifecycleRepo
import com.you.plot.core.domain.repos.BeaconUploadRepo
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

// Creates a remote beacon and stores its share details locally.
class CreateBeaconUseCase @Inject constructor(
    private val beaconLifecycleRepo: BeaconLifecycleRepo,
) {
    // Returns the link details needed by the owner share flow.
    suspend operator fun invoke(activityId: Long, request: BeaconCreateRequest): BeaconCredentials =
        beaconLifecycleRepo.create(activityId, request)
}

// Loads the share details for a locally known beacon.
class GetBeaconCredentialsUseCase @Inject constructor(
    private val beaconLifecycleRepo: BeaconLifecycleRepo,
) {
    // Returns the plan's current share details when available.
    suspend operator fun invoke(activityId: Long): BeaconCredentials? =
        beaconLifecycleRepo.getCredentials(activityId)
}

// Rotates the viewer link for the current plan beacon.
class ResetBeaconLinkUseCase @Inject constructor(
    private val beaconLifecycleRepo: BeaconLifecycleRepo,
) {
    // Returns the new link after the old slug stops resolving.
    suspend operator fun invoke(activityId: Long): BeaconCredentials =
        beaconLifecycleRepo.resetLink(activityId)
}

// Observes non-secret beacon state persisted in Room.
class ObserveBeaconStateUseCase @Inject constructor(
    private val beaconLifecycleRepo: BeaconLifecycleRepo,
) {
    // Emits state changes for the selected activity.
    operator fun invoke(activityId: Long): Flow<com.you.plot.core.domain.entity.BeaconLocalState?> =
        beaconLifecycleRepo.observeState(activityId)
}

// Observes all locally stored beacon links and their activity summaries.
class ObserveBeaconDashboardUseCase @Inject constructor(
    private val beaconLifecycleRepo: BeaconLifecycleRepo,
) {
    // Emits current and past beacon rows for the dashboard.
    operator fun invoke(): Flow<List<BeaconDashboardItem>> = beaconLifecycleRepo.observeDashboard()
}

// Updates a running beacon's visibility state and statistics.
class SetBeaconStateUseCase @Inject constructor(
    private val beaconLifecycleRepo: BeaconLifecycleRepo,
) {
    // Publishes the selected state for an active local beacon.
    suspend operator fun invoke(
        activityId: Long,
        status: BeaconPublishStatus,
        stats: BeaconStats? = null,
    ) = beaconLifecycleRepo.setState(activityId, status, stats)
}

// Changes whether viewers can open the beacon's photo gallery.
class SetBeaconGalleryVisibilityUseCase @Inject constructor(
    private val beaconLifecycleRepo: BeaconLifecycleRepo,
) {
    // Applies gallery visibility to the remote beacon and local state.
    suspend operator fun invoke(activityId: Long, enabled: Boolean) =
        beaconLifecycleRepo.setGalleryVisibility(activityId, enabled)
}

// Publishes updated activity statistics without changing beacon visibility state.
class UpdateBeaconStatsUseCase @Inject constructor(
    private val beaconLifecycleRepo: BeaconLifecycleRepo,
) {
    // Updates viewer progress while preserving a paused or live state.
    suspend operator fun invoke(activityId: Long, stats: BeaconStats) =
        beaconLifecycleRepo.updateStats(activityId, stats)
}

// Ends a beacon and applies the selected viewer retention window.
class EndBeaconUseCase @Inject constructor(
    private val beaconLifecycleRepo: BeaconLifecycleRepo,
) {
    // Ends remote sharing while retaining its local history row.
    suspend operator fun invoke(activityId: Long, retentionHours: Int = BeaconRetentionHours.DEFAULT) =
        beaconLifecycleRepo.end(activityId, retentionHours)
}

// Deletes a beacon link and clears its local upload association.
class DeleteBeaconUseCase @Inject constructor(
    private val beaconLifecycleRepo: BeaconLifecycleRepo,
) {
    // Revokes the remote link before clearing local beacon data.
    suspend operator fun invoke(activityId: Long) = beaconLifecycleRepo.delete(activityId)
}

// Uploads all currently eligible points for one beacon.
class FlushBeaconPointsUseCase @Inject constructor(
    private val beaconUploadRepo: BeaconUploadRepo,
) {
    // Returns whether the queue drained, paused, ended, or awaits its delay.
    suspend operator fun invoke(activityId: Long) = beaconUploadRepo.flush(activityId)
}
