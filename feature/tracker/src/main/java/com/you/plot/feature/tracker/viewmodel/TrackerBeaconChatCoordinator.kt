package com.you.plot.feature.tracker.viewmodel

import android.content.Context
import com.you.plot.core.domain.entity.ActivityActivity
import com.you.plot.core.domain.entity.BeaconChatMode
import com.you.plot.core.domain.entity.BeaconPublishStatus
import com.you.plot.feature.tracker.R
import com.you.plot.feature.tracker.utils.TrackerUiState
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

// Keeps owner chat polling and actions out of the activity tracking ViewModel.
class TrackerBeaconChatCoordinator @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val beaconController: TrackerBeaconController,
) {
    private var refreshJob: Job? = null

    // Creates an owner beacon with the selected sharing preferences.
    fun create(
        activity: ActivityActivity,
        alias: String,
        delaySeconds: Int,
        showSpeed: Boolean,
        mode: BeaconChatMode,
        scope: CoroutineScope,
        state: MutableStateFlow<TrackerUiState>,
    ) = runBeaconAction(scope, state) {
        beaconController.create(activity, alias, delaySeconds, showSpeed, mode)
    }

    // Changes whether the viewer position updates are live or paused.
    fun setBeaconState(
        activity: ActivityActivity,
        status: BeaconPublishStatus,
        scope: CoroutineScope,
        state: MutableStateFlow<TrackerUiState>,
    ) = runBeaconAction(scope, state) { beaconController.setState(activity, status) }

    // Ends owner sharing while preserving the recorded activity.
    fun end(activityId: Long, scope: CoroutineScope, state: MutableStateFlow<TrackerUiState>) =
        runBeaconAction(scope, state) { beaconController.end(activityId) }

    // Rotates the link without changing the live beacon session.
    fun resetLink(activityId: Long, scope: CoroutineScope, state: MutableStateFlow<TrackerUiState>) =
        runBeaconAction(scope, state) { beaconController.resetLink(activityId) }

    // Refreshes chat history while the active tracker screen is open.
    fun observe(activityId: Long, scope: CoroutineScope, state: MutableStateFlow<TrackerUiState>) {
        refreshJob?.cancel()
        state.update { it.copy(isBeaconChatLoading = true) }
        refreshJob = scope.launch {
            while (isActive) {
                runCatching { beaconController.getChat(activityId) }
                    .onSuccess { messages -> state.update { it.copy(
                        beaconChatMessages = messages,
                        beaconChatError = null,
                        isBeaconChatLoading = false,
                    ) } }
                    .onFailure { state.update { it.copy(
                        beaconChatError = context.getString(R.string.beacon_chat_unavailable),
                        isBeaconChatLoading = false,
                    ) } }
                delay(CHAT_REFRESH_MILLIS)
            }
        }
    }

    // Sends a message and reloads the conversation after the server confirms it.
    fun send(activityId: Long, body: String, scope: CoroutineScope, state: MutableStateFlow<TrackerUiState>) =
        launchAction(scope, state) {
            beaconController.sendChatMessage(activityId, body.trim().take(MAX_CHAT_LENGTH))
            state.update { it.copy(beaconChatMessages = beaconController.getChat(activityId)) }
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
}

private const val CHAT_REFRESH_MILLIS = 15_000L
private const val MAX_CHAT_LENGTH = 500
private const val DELETE_ACTION = "delete_message"
