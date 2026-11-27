package com.you.plot.core.domain.usecase.tracker

import com.you.plot.core.common.entity.GeoFix
import com.you.plot.core.domain.repos.TrackPointRepo
import javax.inject.Inject

// Persists one full-fidelity location fix from the tracking service.
class RecordTrackPointUseCase @Inject constructor(
    private val trackPointRepo: TrackPointRepo,
) {
    // Saves one location fix and returns its sequence.
    suspend operator fun invoke(activityId: Long, fix: GeoFix): Long =
        trackPointRepo.record(activityId, fix)
}
