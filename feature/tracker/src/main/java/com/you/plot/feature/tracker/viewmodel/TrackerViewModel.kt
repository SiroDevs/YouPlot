package com.you.plot.feature.tracker.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.you.plot.core.common.entity.ActivityStatus
import com.you.plot.core.data.repos.PreferencesRepo
import com.you.plot.core.domain.entity.ActivityActivity
import com.you.plot.core.domain.entity.BeaconChatMode
import com.you.plot.core.domain.entity.BeaconPublishStatus
import com.you.plot.core.domain.entity.BeaconSetupPreferences
import com.you.plot.core.domain.entity.WaypointProgress
import com.you.plot.core.domain.repos.ActivityRepo
import com.you.plot.core.domain.usecase.tracker.GetActiveActivityUseCase
import com.you.plot.core.domain.usecase.tracker.ObserveActivityUseCase
import com.you.plot.core.domain.usecase.tracker.StartActivityUseCase
import com.you.plot.feature.tracker.service.TrackingService
import com.you.plot.feature.tracker.R
import com.you.plot.feature.tracker.utils.TrackerUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class TrackerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val startActivityUseCase: StartActivityUseCase,
    private val getActiveActivityUseCase: GetActiveActivityUseCase,
    private val observeActivityUseCase: ObserveActivityUseCase,
    private val activityRepo: ActivityRepo,
    private val beaconController: TrackerBeaconController,
    private val chatCoordinator: TrackerBeaconChatCoordinator,
    private val galleryCoordinator: TrackerBeaconGalleryCoordinator,
    private val trackingServiceController: TrackerServiceController,
    private val preferencesRepo: PreferencesRepo,
) : ViewModel() {
    private val planId: Long = checkNotNull(savedStateHandle["planId"])
    private val _state = MutableStateFlow(TrackerUiState(beaconSetupPreferences = preferencesRepo.beaconSetupPreferences))
    val state: StateFlow<TrackerUiState> = _state.asStateFlow()

    private var activityJob: Job? = null
    private var beaconJob: Job? = null
    private var dismissedStopWaypointId: Long? = null

    init {
        loadOrCreateActivity()
    }

    private fun loadOrCreateActivity() {
        viewModelScope.launch {
            val existing = getActiveActivityUseCase()
            if (existing != null && existing.planId == planId) {
                observeActivity(existing.id)
                startServiceWhenReady(existing)
            } else {
                _state.update { it.copy(isLoading = false) }
            }
        }
    }

    private fun observeActivity(id: Long) {
        activityJob?.cancel()
        beaconJob?.cancel()
        beaconJob = viewModelScope.launch {
            beaconController.observe(id).collect { beacon ->
                _state.update { currentState -> currentState.copy(beacon = beacon) }
            }
        }
        chatCoordinator.observe(id, viewModelScope, _state)
        galleryCoordinator.observe(id, viewModelScope, _state)
        activityJob = viewModelScope.launch {
            observeActivityUseCase(id).collect { activity ->
                val visibleActivity = activity?.takeUnless { it.status == ActivityStatus.COMPLETED }
                val pendingStop = pendingStopReminder(visibleActivity)
                _state.update {
                    it.copy(
                        activity = visibleActivity,
                        pendingStopWaypoint = pendingStop,
                        showFullScreenStopReminder = pendingStop != null,
                        isLoading = false,
                    )
                }
            }
        }
    }

    private fun pendingStopReminder(activity: ActivityActivity?): WaypointProgress? {
        val pendingId = activity?.pendingStopWaypointId
        if (pendingId == null) {
            dismissedStopWaypointId = null
            return null
        }
        if (pendingId == dismissedStopWaypointId) return null
        return activity.waypointProgress.firstOrNull { it.waypoint.id == pendingId }
    }

    private fun startServiceWhenReady(activity: ActivityActivity) {
        if (activity.status != ActivityStatus.IN_PROGRESS || !_state.value.allPermissionsGranted) return
        runCatching { trackingServiceController.start(activity.id) }
            .onFailure { error -> _state.update { it.copy(error = error.message) } }
    }

    private fun sendServiceAction(action: String) {
        trackingServiceController.send(action)
    }
    fun onLocationPermissionResult(granted: Boolean) {
        _state.update { it.copy(locationPermissionGranted = granted) }; _state.value.activity?.let(::startServiceWhenReady)
    }
    // Stores notification permission state and resumes an active tracker when allowed.
    fun onNotificationPermissionResult(granted: Boolean) {
        _state.update { it.copy(notificationPermissionGranted = granted) }; _state.value.activity?.let(::startServiceWhenReady)
    }
    fun onLocationServicesResult(enabled: Boolean) {
        _state.update { it.copy(locationServicesEnabled = enabled) }; _state.value.activity?.let(::startServiceWhenReady)
    }

    fun showPermissionRationale() = _state.update { it.copy(showPermissionRationale = true) }
    fun dismissPermissionRationale() = _state.update { it.copy(showPermissionRationale = false) }
    fun startActivity(beaconSetup: BeaconSetupPreferences? = null) {
        if (!_state.value.allPermissionsGranted) {
            _state.update { it.copy(showPermissionRationale = true) }
            return
        }

        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            runCatching { startActivityUseCase(planId) }
                .onSuccess { id ->
                    observeActivity(id)
                    activityRepo.getActivityById(id)?.let { activity ->
                        startServiceWhenReady(activity)
                        beaconSetup?.let { chatCoordinator.create(activity, it, viewModelScope, _state) }
                    }
                }
                .onFailure { error ->
                    _state.update { it.copy(isLoading = false, error = error.message) }
                }
        }
    }

    fun onStopAcknowledged() {
        dismissedStopWaypointId = _state.value.pendingStopWaypoint?.waypoint?.id
        _state.update { it.copy(pendingStopWaypoint = null, showFullScreenStopReminder = false) }
        sendServiceAction(TrackingService.ACTION_ACKNOWLEDGE_STOP)
    }

    fun onStopIgnored() {
        dismissedStopWaypointId = _state.value.pendingStopWaypoint?.waypoint?.id
        _state.update { it.copy(pendingStopWaypoint = null, showFullScreenStopReminder = false) }
        sendServiceAction(TrackingService.ACTION_IGNORE_STOP)
    }

    fun pauseActivity() = sendServiceAction(TrackingService.ACTION_PAUSE)

    fun resumeActivity() = sendServiceAction(TrackingService.ACTION_RESUME)

    fun completeActivity() = sendServiceAction(TrackingService.ACTION_STOP)

    // Saves the owner's reusable live-sharing preferences.
    fun saveBeaconSetupPreferences(preferences: BeaconSetupPreferences) {
        preferencesRepo.beaconSetupPreferences = preferences
        _state.update { it.copy(beaconSetupPreferences = preferences) }
    }

    fun createBeacon(preferences: BeaconSetupPreferences) {
        saveBeaconSetupPreferences(preferences)
        val activity = _state.value.activity ?: return
        chatCoordinator.create(activity, preferences, viewModelScope, _state)
    }

    // Pauses or resumes viewer updates for the active activity.
    fun setBeaconState(status: BeaconPublishStatus) {
        val activity = _state.value.activity ?: return
        chatCoordinator.setBeaconState(activity, status, viewModelScope, _state)
    }

    // Ends link sharing for the active activity.
    fun endBeacon() = withActivityId { chatCoordinator.end(it, viewModelScope, _state) }
    // Rotates the viewer link while keeping the beacon active.
    fun resetBeaconLink() = withActivityId { chatCoordinator.resetLink(it, viewModelScope, _state) }

    // Sends an owner reply and refreshes the visible conversation.
    fun sendBeaconChatMessage(body: String) {
        withActivityId { chatCoordinator.send(it, body, viewModelScope, _state) }
    }

    // Refreshes recent messages after a manual request from the owner panel.
    fun refreshBeaconChat() {
        withActivityId { chatCoordinator.refresh(it, viewModelScope, _state) }
    }

    // Moderates one chat message and removes deleted content immediately.
    fun moderateBeaconChat(messageId: String, action: String) {
        withActivityId { chatCoordinator.moderate(it, messageId, action, viewModelScope, _state) }
    }

    // Changes who may send messages while the beacon remains active.
    fun setBeaconChatMode(mode: BeaconChatMode) {
        withActivityId { chatCoordinator.setMode(it, mode, viewModelScope, _state) }
    }

    fun onBeaconGalleryEvent(event: TrackerBeaconGalleryEvent) = withActivityId {
        galleryCoordinator.handle(it, event, viewModelScope, _state)
    }

    private fun withActivityId(action: (Long) -> Unit) {
        _state.value.activity?.id?.let(action)
    }

    fun clearError() = _state.update { it.copy(error = null) }

    override fun onCleared() {
        super.onCleared()
        activityJob?.cancel()
        beaconJob?.cancel()
        chatCoordinator.cancel()
    }
}
