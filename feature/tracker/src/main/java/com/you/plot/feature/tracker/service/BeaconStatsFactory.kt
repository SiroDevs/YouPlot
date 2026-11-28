package com.you.plot.feature.tracker.service

import com.you.plot.core.domain.entity.ActivityActivity
import com.you.plot.core.domain.entity.BeaconStats
import com.you.plot.core.domain.repos.PlanRepo
import com.you.plot.core.domain.schedule.ScheduleNames
import javax.inject.Inject

// Builds viewer progress from the active activity and its plan schedule.
class BeaconStatsFactory @Inject constructor(
    private val planRepo: PlanRepo,
) {
    // Adds the closest scheduled plan day that has started by this activity's start time.
    suspend fun create(activity: ActivityActivity): BeaconStats {
        val plan = planRepo.getPlanById(activity.planId)
        val startedAt = activity.startedAt
        val currentDay = if (plan == null || startedAt == null) null else {
            plan.events.asSequence()
                .filter { it.name == ScheduleNames.BEGIN && it.plannedTime <= startedAt }
                .maxByOrNull { it.plannedTime }
                ?.dayNumber
                ?.takeIf { it in 1..plan.numberOfDays }
        }
        val nextWaypoint = activity.waypointProgress.firstOrNull { !it.isReached && !it.wasSkipped }
        return BeaconStats(
            distanceKm = activity.distCovered,
            elapsedSeconds = activity.elapsedTime,
            etaMillis = activity.estimatedCompletion,
            nextWaypoint = nextWaypoint?.waypoint?.name,
            planDay = currentDay,
            planDays = if (currentDay != null) plan?.numberOfDays else null,
        )
    }
}
