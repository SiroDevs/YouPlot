package com.you.plot.feature.tracker.viewmodel

import com.you.plot.core.domain.entity.ActivityActivity
import com.you.plot.core.domain.entity.BeaconCreateRequest
import com.you.plot.core.domain.entity.BeaconRetentionHours
import com.you.plot.core.domain.entity.BeaconPublishStatus
import com.you.plot.core.domain.entity.BeaconChatMessage
import com.you.plot.core.domain.entity.BeaconChatMode
import com.you.plot.core.domain.entity.BeaconChatRealtimeEvent
import com.you.plot.core.domain.repos.BeaconChatRepo
import com.you.plot.core.domain.entity.BeaconSetupPreferences
import com.you.plot.core.domain.repos.RouteRepo
import com.you.plot.core.domain.usecase.tracker.CreateBeaconUseCase
import com.you.plot.core.domain.usecase.tracker.EndBeaconUseCase
import com.you.plot.core.domain.usecase.tracker.GetBeaconCredentialsUseCase
import com.you.plot.core.domain.usecase.tracker.ObserveBeaconStateUseCase
import com.you.plot.core.domain.usecase.tracker.SetBeaconStateUseCase
import com.you.plot.core.domain.usecase.tracker.ResetBeaconLinkUseCase
import com.you.plot.feature.tracker.service.BeaconStatsFactory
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
    private val resetBeaconLink: ResetBeaconLinkUseCase,
    private val routeRepo: RouteRepo,
    private val chatRepo: BeaconChatRepo,
    private val statsFactory: BeaconStatsFactory,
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
                    chatMode = BeaconChatMode.entries.firstOrNull { it.value == state.chatMode }
                        ?: BeaconChatMode.MEMBERS,
                    galleryEnabled = state.galleryEnabled,
                )
            }
        }

    // Creates a beacon with the activity route and user-selected sharing options.
    suspend fun create(
        activity: ActivityActivity,
        preferences: BeaconSetupPreferences,
    ) {
        val alias = preferences.alias.trim()
        require(alias.isNotBlank()) { "Beacon alias is required." }
        require(alias.length <= MAX_ALIAS_LENGTH) { "Beacon alias is too long." }
        val route = routeRepo.getRouteById(activity.routeId)
        createBeacon(
            activity.id,
            BeaconCreateRequest(
                alias = alias,
                title = route?.name,
                sport = route?.sportType?.name,
                showSpeed = preferences.showSpeed,
                chatMode = preferences.chatMode.value,
                delaySeconds = preferences.delaySeconds,
                expiresInHours = preferences.expiresInHours,
                route = route,
                waypointEtas = activity.waypointProgress.associate { progress ->
                    progress.waypoint.id to progress.estimatedArrival
                },
            ),
        )
        setBeaconState(activity.id, BeaconPublishStatus.LIVE, statsFactory.create(activity))
    }

    // Changes viewer access while publishing safe current activity statistics.
    suspend fun setState(activity: ActivityActivity, status: BeaconPublishStatus) {
        setBeaconState(
            activityId = activity.id,
            status = status,
            stats = statsFactory.create(activity),
        )
    }

    // Ends sharing and applies the selected replay retention window.
    suspend fun end(activityId: Long, retentionHours: Int = BeaconRetentionHours.DEFAULT) =
        endBeacon(activityId, retentionHours)

    // Rotates the viewer link while the beacon continues publishing.
    suspend fun resetLink(activityId: Long) = resetBeaconLink(activityId)

    // Loads recent owner-visible chat messages for the tracker screen.
    suspend fun getChat(activityId: Long): List<BeaconChatMessage> = chatRepo.getMessages(activityId)

    // Observes private chat events for the owner beacon.
    fun observeChat(activityId: Long): Flow<BeaconChatRealtimeEvent> = chatRepo.observeMessages(activityId)

    // Sends a bounded message through the owner's account session.
    suspend fun sendChatMessage(activityId: Long, body: String): BeaconChatMessage =
        chatRepo.sendMessage(activityId, body)

    // Deletes a message or mutes the viewer who sent it.
    suspend fun moderateChat(activityId: Long, messageId: String, action: String) =
        chatRepo.moderate(activityId, messageId, action)

    // Applies a chat access mode and persists it alongside local beacon state.
    suspend fun setChatMode(activityId: Long, mode: BeaconChatMode) = chatRepo.setMode(activityId, mode)
}

private const val MAX_ALIAS_LENGTH = 32
