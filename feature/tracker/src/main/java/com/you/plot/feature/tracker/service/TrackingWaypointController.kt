package com.you.plot.feature.tracker.service

import com.you.plot.core.common.entity.LatLng
import com.you.plot.core.domain.entity.ActivityActivity
import com.you.plot.core.domain.entity.WaypointProgress
import com.you.plot.core.domain.repos.ActivityRepo
import javax.inject.Inject

class TrackingWaypointController @Inject constructor(
    private val activityRepo: ActivityRepo,
) {
    private val stopVerifier = StopVerifier()

    fun restore(activity: ActivityActivity) {
        val activeId = activity.activeStopWaypointId
        val waypoint = activity.waypointProgress.firstOrNull { it.waypoint.id == activeId }
        if (waypoint == null) {
            stopVerifier.cancel()
        } else {
            stopVerifier.begin(waypoint, activity.currentLocation)
        }
    }

    suspend fun onLocation(activityId: Long, location: LatLng): ActivityActivity? {
        var activity = activityRepo.getActivityById(activityId) ?: return null
        var changed = false
        val activeStopId = activity.activeStopWaypointId
        if (activeStopId != null) {
            val result = stopVerifier.advance(location)
            activity = when (result.outcome) {
                StopVerifier.Outcome.SKIPPED -> activity.withSkippedStop(result.waypoint).also { changed = true }
                StopVerifier.Outcome.CONFIRMED -> activity.copy(activeStopWaypointId = null).also { changed = true }
                StopVerifier.Outcome.ONGOING -> activity
            }
        }

        if (activity.pendingStopWaypointId == null) {
            val arrived = activity.waypointProgress.firstOrNull { progress ->
                progress.isReached &&
                    !progress.wasSkipped &&
                    progress.waypoint.isStopPlanned &&
                    progress.waypoint.id != activity.lastStopReminderWaypointId
            }
            if (arrived != null) {
                changed = true
                activity = activity.copy(
                    pendingStopWaypointId = arrived.waypoint.id,
                    lastStopReminderWaypointId = arrived.waypoint.id,
                )
            }
        }

        if (changed) activityRepo.updateActivity(activity)
        return activity
    }

    suspend fun acknowledge(activity: ActivityActivity) {
        val stopId = activity.pendingStopWaypointId ?: return
        val stop = activity.waypointProgress.firstOrNull { it.waypoint.id == stopId } ?: return
        stopVerifier.begin(stop, activity.currentLocation)
        activityRepo.updateActivity(
            activity.copy(pendingStopWaypointId = null, activeStopWaypointId = stopId),
        )
    }

    suspend fun ignore(activity: ActivityActivity) {
        stopVerifier.cancel()
        activityRepo.updateActivity(
            activity.copy(pendingStopWaypointId = null, activeStopWaypointId = null),
        )
    }

    private fun ActivityActivity.withSkippedStop(stop: WaypointProgress?): ActivityActivity {
        val skippedId = stop?.waypoint?.id ?: return copy(activeStopWaypointId = null)
        return copy(
            activeStopWaypointId = null,
            waypointProgress = waypointProgress.map { progress ->
                if (progress.waypoint.id == skippedId) progress.copy(wasSkipped = true) else progress
            },
        )
    }
}
