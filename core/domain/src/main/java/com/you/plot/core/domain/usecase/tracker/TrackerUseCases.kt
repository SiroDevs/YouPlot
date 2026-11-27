package com.you.plot.core.domain.usecase.tracker

import com.you.plot.core.common.entity.LatLng
import com.you.plot.core.common.entity.GeoFix
import com.you.plot.core.common.entity.ActivityStatus
import com.you.plot.core.domain.entity.ActivityActivity
import com.you.plot.core.domain.entity.WaypointProgress
import com.you.plot.core.domain.repos.PlanRepo
import com.you.plot.core.domain.repos.RouteRepo
import com.you.plot.core.domain.repos.ActivityRepo
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import kotlin.math.*

class StartActivityUseCase @Inject constructor(
    private val activityRepo: ActivityRepo,
    private val planRepo: PlanRepo,
    private val routeRepo: RouteRepo,
) {
    suspend operator fun invoke(planId: Long): Long {
        val plan = requireNotNull(planRepo.getPlanById(planId)) { "Plan not found" }
        val route = requireNotNull(routeRepo.getRouteById(plan.routeId)) { "Route not found" }

        val nowMs = System.currentTimeMillis()
        // Generated schedules name stops Breakfast / Lunch / Pitstop n instead of linking them to
        // map waypoints, so when a waypoint has no event, estimate its arrival from distance and speed.
        val speed = plan.avgSpeed.coerceAtLeast(1.0)
        val waypointProgress = route.waypoints.map { wp ->
            val event = plan.events.firstOrNull { it.waypointId == wp.id }
            val estimated = event?.plannedTime
                ?: (nowMs + (wp.distFromStart / speed * 3_600_000L).toLong())
            WaypointProgress(
                waypoint = wp,
                plannedArrival = estimated,
                estimatedArrival = estimated,
                distRemaining = route.totalDist,
            )
        }

        // Estimated completion = start + (total distance / avg speed) hours
        val estimatedCompletion =
            nowMs + ((route.totalDist / plan.avgSpeed) * 3_600_000L).toLong()

        val activity = ActivityActivity(
            planId = planId,
            routeId = plan.routeId,
            status = ActivityStatus.IN_PROGRESS,
            startedAt = nowMs,
            waypointProgress = waypointProgress,
            estimatedCompletion = estimatedCompletion,
        )
        return activityRepo.saveActivity(activity)
    }
}

class UpdateActivityLocationUseCase @Inject constructor(
    private val activityRepo: ActivityRepo,
) {
    suspend operator fun invoke(
        activityId: Long,
        fix: GeoFix,
    ) {
        val activity = activityRepo.getActivityById(activityId) ?: return
        if (activity.status != ActivityStatus.IN_PROGRESS) return
        val elapsedSeconds = activity.elapsedSecondsAt(fix.recordedAtMillis)
        val speedKmh = fix.speedMetersPerSecond?.times(3.6)
            ?: activity.currentSpeed
        val updated = activity.recalculate(
            LatLng(fix.latitude, fix.longitude),
            speedKmh.coerceIn(0.0, MAX_SPEED_KMH),
            elapsedSeconds.coerceAtLeast(activity.elapsedTime),
        )
        activityRepo.updateActivity(updated)
    }
}

class PauseActivityUseCase @Inject constructor(private val activityRepo: ActivityRepo) {
    suspend operator fun invoke(activityId: Long) {
        val activity = activityRepo.getActivityById(activityId) ?: return
        if (activity.status != ActivityStatus.IN_PROGRESS) return
        val now = System.currentTimeMillis()
        activityRepo.updateActivity(
            activity.copy(
                status = ActivityStatus.PAUSED,
                elapsedTime = activity.elapsedSecondsAt(now),
                pausedAt = now,
            ),
        )
    }
}

class ResumeActivityUseCase @Inject constructor(private val activityRepo: ActivityRepo) {
    suspend operator fun invoke(activityId: Long) {
        val activity = activityRepo.getActivityById(activityId) ?: return
        if (activity.status != ActivityStatus.PAUSED) return
        val now = System.currentTimeMillis()
        val pausedAt = activity.pausedAt ?: now
        activityRepo.updateActivity(
            activity.copy(
                status = ActivityStatus.IN_PROGRESS,
                pausedDurationMs = activity.pausedDurationMs + (now - pausedAt).coerceAtLeast(0L),
                pausedAt = null,
            ),
        )
    }
}

class CompleteActivityUseCase @Inject constructor(private val activityRepo: ActivityRepo) {
    suspend operator fun invoke(activityId: Long) {
        val activity = activityRepo.getActivityById(activityId) ?: return
        val elapsed = if (activity.status == ActivityStatus.IN_PROGRESS) {
            activity.elapsedSecondsAt(System.currentTimeMillis())
        } else {
            activity.elapsedTime
        }
        activityRepo.updateActivity(
            activity.copy(
                status = ActivityStatus.COMPLETED,
                elapsedTime = elapsed,
                pausedAt = null,
            ),
        )
    }
}

class GetActiveActivityUseCase @Inject constructor(private val activityRepo: ActivityRepo) {
    suspend operator fun invoke(): ActivityActivity? = activityRepo.getActiveActivity()
}

class ObserveActivityUseCase @Inject constructor(private val activityRepo: ActivityRepo) {
    operator fun invoke(activityId: Long): Flow<ActivityActivity?> =
        activityRepo.observeActivityById(activityId)
}

class GetActivitysByPlanUseCase @Inject constructor(private val activityRepo: ActivityRepo) {
    operator fun invoke(planId: Long): Flow<List<ActivityActivity>> =
        activityRepo.getActivitysByPlanId(planId)
}

// ─── recalculate: ETAs, distances, estimated completion ──────────────────────

fun ActivityActivity.recalculate(
    newLocation: LatLng,
    speedKmh: Double,
    elapsedSeconds: Long,
): ActivityActivity {
    val distanceDelta = currentLocation?.distanceTo(newLocation) ?: 0.0
    val newDistance = distCovered + distanceDelta
    val nowMs = System.currentTimeMillis()

    val updatedProgress = waypointProgress.map { wp ->
        if (wp.isReached) return@map wp
        val waypointFraction = wp.waypoint.orderIndex.toDouble() /
            waypointProgress.size.coerceAtLeast(1)
        val totalDist = waypointProgress.lastOrNull()?.distRemaining
            ?.plus(newDistance) ?: newDistance
        val remaining = (waypointFraction * totalDist - newDistance).coerceAtLeast(0.0)
        val etaMs = if (speedKmh > 0)
            nowMs + ((remaining / speedKmh) * 3_600_000L).toLong()
        else wp.estimatedArrival

        wp.copy(
            distRemaining = remaining,
            estimatedArrival = etaMs,
            isReached = remaining <= 0.05,
        )
    }

    // Recalculate estimated completion from current position and speed
    val lastWp = updatedProgress.lastOrNull()
    val distToFinish = lastWp?.distRemaining ?: 0.0
    val newCompletion = if (speedKmh > 0)
        nowMs + ((distToFinish / speedKmh) * 3_600_000L).toLong()
    else estimatedCompletion

    return copy(
        currentLocation = newLocation,
        currentSpeed = speedKmh,
        distCovered = newDistance,
        elapsedTime = elapsedSeconds,
        waypointProgress = updatedProgress,
        estimatedCompletion = newCompletion,
    )
}

fun ActivityActivity.elapsedSecondsAt(timestampMs: Long): Long {
    val activityStart = startedAt ?: return elapsedTime
    val effectiveEnd = if (status == ActivityStatus.PAUSED) pausedAt ?: timestampMs else timestampMs
    return ((effectiveEnd - activityStart - pausedDurationMs) / 1000L).coerceAtLeast(0L)
}

/** Haversine distance between two LatLng points in km */
fun LatLng.distanceTo(other: LatLng): Double {
    val r = 6371.0
    val dLat = Math.toRadians(other.latitude - latitude)
    val dLng = Math.toRadians(other.longitude - longitude)
    val a = sin(dLat / 2).pow(2) +
        cos(Math.toRadians(latitude)) * cos(Math.toRadians(other.latitude)) *
        sin(dLng / 2).pow(2)
    return r * 2 * atan2(sqrt(a), sqrt(1 - a))
}

private const val MAX_SPEED_KMH = 200.0
