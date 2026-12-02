package com.you.plot.feature.tracker.viewmodel

import android.content.Context
import com.you.plot.core.domain.entity.ActivityActivity
import com.you.plot.core.domain.entity.BeaconChatMessage
import com.you.plot.core.domain.entity.BeaconChatMode
import com.you.plot.core.domain.entity.BeaconChatRealtimeEvent
import com.you.plot.core.domain.entity.BeaconPublishStatus
import com.you.plot.core.domain.entity.BeaconSetupPreferences
import com.you.plot.feature.tracker.R
import com.you.plot.feature.tracker.utils.TrackerUiState
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

// Keeps owner chat streaming and actions out of the activity tracking ViewModel.
class TrackerBeaconChatCoordinator @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val beaconController: TrackerBeaconController,
) {
    private var refreshJob: Job? = null

    // Creates an owner beacon with the selected sharing preferences.
    fun create(
        activity: ActivityActivity,
        preferences: BeaconSetupPreferences,
        scope: CoroutineScope,
        state: MutableStateFlow<TrackerUiState>,
    ) = runBeaconAction(scope, state) {
        beaconController.create(activity, preferences)
    }

    // Changes whether the viewer position updates are live or paused.
    fun setBeaconState(
        activity: ActivityActivity,
        status: BeaconPublishStatus,
        scope: CoroutineScope,
        state: MutableStateFlow<TrackerUiState>,
    ) = runBeaconAction(scope, state) { beaconController.setState(activity, status) }

    // Ends owner sharing while preserving the recorded activity.
    fun end(
        activityId: Long,
        retentionHours: Int,
        scope: CoroutineScope,
        state: MutableStateFlow<TrackerUiState>,
    ) = runBeaconAction(scope, state) { beaconController.end(activityId, retentionHours) }

    // Rotates the link without changing the live beacon session.
    fun resetLink(activityId: Long, scope: CoroutineScope, state: MutableStateFlow<TrackerUiState>) =
        runBeaconAction(scope, state) { beaconController.resetLink(activityId) }

    // Streams private chat events and reloads history whenever the channel reconnects.
    fun observe(activityId: Long, scope: CoroutineScope, state: MutableStateFlow<TrackerUiState>) {
        refreshJob?.cancel()
        state.update { it.copy(isBeaconChatLoading = true) }
        refreshJob = scope.launch {
            try {
                beaconController.observeChat(activityId).collect { event ->
                    when (event) {
                        BeaconChatRealtimeEvent.Connected -> reloadHistory(activityId, state)
                        BeaconChatRealtimeEvent.Disconnected -> state.update { it.copy(
                            beaconChatError = context.getString(R.string.beacon_chat_unavailable),
                            isBeaconChatLoading = false,
                        ) }
                        is BeaconChatRealtimeEvent.MessageReceived -> state.update { current -> current.copy(
                            beaconChatMessages = mergeMessage(current.beaconChatMessages, event.message),
                        ) }
                        is BeaconChatRealtimeEvent.MessageDeleted -> state.update { current -> current.copy(
                            beaconChatMessages = current.beaconChatMessages.filterNot { it.id == event.messageId },
                        ) }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                state.update { it.copy(
                    beaconChatError = context.getString(R.string.beacon_chat_unavailable),
                    isBeaconChatLoading = false,
                ) }
            }
        }
    }

    // Sends a message and inserts the server-confirmed result into the conversation.
    fun send(activityId: Long, body: String, scope: CoroutineScope, state: MutableStateFlow<TrackerUiState>) =
        launchAction(scope, state) {
            val message = beaconController.sendChatMessage(activityId, body.trim().take(MAX_CHAT_LENGTH))
            state.update { current -> current.copy(
                beaconChatMessages = mergeMessage(current.beaconChatMessages, message),
            ) }
        }

    // Refreshes history after a manual request from the owner panel.
    fun refresh(activityId: Long, scope: CoroutineScope, state: MutableStateFlow<TrackerUiState>) =
        launchAction(scope, state) {
            state.update { it.copy(beaconChatMessages = beaconController.getChat(activityId)) }
        }

    // Applies a delete or mute action and removes deleted content immediately.
    fun moderate(
        activityId: Long,
        messageId: String,
        action: String,
        scope: CoroutineScope,
        state: MutableStateFlow<TrackerUiState>,
    ) = launchAction(scope, state) {
        beaconController.moderateChat(activityId, messageId, action)
        if (action == DELETE_ACTION) {
            state.update { current -> current.copy(
                beaconChatMessages = current.beaconChatMessages.filterNot { it.id == messageId },
            ) }
        }
    }

    // Changes who may send messages while the beacon remains active.
    fun setMode(activityId: Long, mode: BeaconChatMode, scope: CoroutineScope, state: MutableStateFlow<TrackerUiState>) =
        launchAction(scope, state) { beaconController.setChatMode(activityId, mode) }

    fun cancel() = refreshJob?.cancel()

    private fun launchAction(
        scope: CoroutineScope,
        state: MutableStateFlow<TrackerUiState>,
        action: suspend () -> Unit,
    ) = scope.launch {
        state.update { it.copy(isBeaconChatLoading = true, beaconChatError = null) }
        try {
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            state.update { it.copy(beaconChatError = context.getString(R.string.beacon_chat_action_failed)) }
        } finally {
            state.update { it.copy(isBeaconChatLoading = false) }
        }
    }

    private fun runBeaconAction(
        scope: CoroutineScope,
        state: MutableStateFlow<TrackerUiState>,
        action: suspend () -> Unit,
    ) = scope.launch {
        state.update { it.copy(isBeaconActionLoading = true, error = null) }
        try {
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            state.update { it.copy(error = context.getString(R.string.beacon_action_failed)) }
        } finally {
            state.update { it.copy(isBeaconActionLoading = false) }
        }
    }

    // Replaces stale UI history after the realtime channel joins or reconnects.
    private suspend fun reloadHistory(activityId: Long, state: MutableStateFlow<TrackerUiState>) {
        try {
            val messages = beaconController.getChat(activityId)
            state.update { current -> current.copy(
                beaconChatMessages = messages,
                beaconChatError = null,
                isBeaconChatLoading = false,
            ) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            state.update { it.copy(
                beaconChatError = context.getString(R.string.beacon_chat_unavailable),
                isBeaconChatLoading = false,
            ) }
        }
    }

    // Merges unique messages and keeps them in chronological order.
    private fun mergeMessages(
        current: List<BeaconChatMessage>,
        updates: List<BeaconChatMessage>,
    ) = (current + updates).distinctBy { it.id }.sortedBy { it.createdAt }

    // Inserts or replaces one message by server ID.
    private fun mergeMessage(
        current: List<BeaconChatMessage>,
        message: BeaconChatMessage,
    ) = mergeMessages(current, listOf(message))
}

private const val MAX_CHAT_LENGTH = 500
private const val DELETE_ACTION = "delete_message"
