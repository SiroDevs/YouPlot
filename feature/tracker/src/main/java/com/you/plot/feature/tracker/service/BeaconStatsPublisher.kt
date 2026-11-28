package com.you.plot.feature.tracker.service

import com.you.plot.core.domain.entity.ActivityActivity
import com.you.plot.core.domain.usecase.tracker.UpdateBeaconStatsUseCase
import javax.inject.Inject

// Publishes changing route progress without changing the beacon's visibility state.
fun interface BeaconStatsPublisher {
    suspend fun publish(activity: ActivityActivity)
}

// Publishes current progress through the stats-only lifecycle operation.
class DefaultBeaconStatsPublisher @Inject constructor(
    private val updateBeaconStats: UpdateBeaconStatsUseCase,
    private val statsFactory: BeaconStatsFactory,
) : BeaconStatsPublisher {
    // Sends the latest stats-only patch for one accepted activity update.
    override suspend fun publish(activity: ActivityActivity) {
        updateBeaconStats(activity.id, statsFactory.create(activity))
    }
}
