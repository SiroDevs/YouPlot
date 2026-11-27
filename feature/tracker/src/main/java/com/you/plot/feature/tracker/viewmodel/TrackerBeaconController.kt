package com.you.plot.feature.tracker.viewmodel

import com.you.plot.core.domain.entity.ActivityActivity
import com.you.plot.core.domain.entity.BeaconCreateRequest
import com.you.plot.core.domain.entity.BeaconPublishStatus
import com.you.plot.core.domain.entity.BeaconStats
import com.you.plot.core.domain.repos.RouteRepo
import com.you.plot.core.domain.usecase.tracker.CreateBeaconUseCase
import com.you.plot.core.domain.usecase.tracker.EndBeaconUseCase
import com.you.plot.core.domain.usecase.tracker.GetBeaconCredentialsUseCase
import com.you.plot.core.domain.usecase.tracker.ObserveBeaconStateUseCase
import com.you.plot.core.domain.usecase.tracker.SetBeaconStateUseCase
import com.you.plot.feature.tracker.utils.TrackerBeaconUiState
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// Coordinates beacon lifecycle requests for the active tracking screen.
class TrackerBeaconController @Inject constructor(
    private val createBeacon: CreateBeaconUseCase,
    private val setBeaconState: SetBeaconStateUseCase,
    private val endBeacon: EndBeaconUseCase,
    private val observeBeaconState: ObserveBeaconStateUseCase,
    private val getBeaconCredentials: GetBeaconCredentialsUseCase,
    private val routeRepo: RouteRepo,
) {
    // Combines public local status with the encrypted share link for display.
    fun observe(activityId: Long): Flow<TrackerBeaconUiState?> =
        observeBeaconState(activityId).map { localState ->
            localState?.let { state ->
                val credentials = getBeaconCredentials(activityId)
                TrackerBeaconUiState(
                    status = state.status,
                    shareUrl = credentials?.shareUrl,
                    showSpeed = state.showSpeed,
                    delaySeconds = state.delaySeconds,
                )
            }
        }

    // Creates a beacon with the activity route and user-selected sharing options.
    suspend fun create(
        activity: ActivityActivity,
        alias: String,
        delaySeconds: Int,
        showSpeed: Boolean,
    ) {
        require(alias.isNotBlank()) { "Beacon alias is required." }
        require(alias.length <= MAX_ALIAS_LENGTH) { "Beacon alias is too long." }
        val route = routeRepo.getRouteById(activity.routeId)
        createBeacon(
            activity.id,
            BeaconCreateRequest(
                alias = alias.trim(),
                title = route?.name,
                sport = route?.sportType?.name,
                showSpeed = showSpeed,
                delaySeconds = delaySeconds,
                route = route,
                waypointEtas = activity.waypointProgress.associate { progress ->
                    progress.waypoint.id to progress.estimatedArrival
                },
            ),
        )
    }

    // Changes viewer access while publishing safe current activity statistics.
    suspend fun setState(activity: ActivityActivity, status: BeaconPublishStatus) {
        val nextWaypoint = activity.waypointProgress.firstOrNull { !it.isReached && !it.wasSkipped }
        setBeaconState(
            activityId = activity.id,
            status = status,
            stats = BeaconStats(
                distanceKm = activity.distCovered,
                elapsedSeconds = activity.elapsedTime,
                etaMillis = activity.estimatedCompletion,
                nextWaypoint = nextWaypoint?.waypoint?.name,
            ),
        )
    }

    // Ends sharing and applies the default one-day retention window.
    suspend fun end(activityId: Long) = endBeacon(activityId, DEFAULT_RETENTION_HOURS)
}

private const val MAX_ALIAS_LENGTH = 32
private const val DEFAULT_RETENTION_HOURS = 24
