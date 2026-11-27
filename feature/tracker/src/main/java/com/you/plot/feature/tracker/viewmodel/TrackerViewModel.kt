package com.you.plot.feature.tracker.viewmodel

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.you.plot.core.common.entity.ActivityStatus
import com.you.plot.core.domain.entity.ActivityActivity
import com.you.plot.core.domain.entity.WaypointProgress
import com.you.plot.core.domain.repos.ActivityRepo
import com.you.plot.core.domain.usecase.tracker.GetActiveActivityUseCase
import com.you.plot.core.domain.usecase.tracker.ObserveActivityUseCase
import com.you.plot.core.domain.usecase.tracker.StartActivityUseCase
import com.you.plot.feature.tracker.service.TrackingService
import com.you.plot.feature.tracker.utils.TrackerUiState
import dagger.hilt.android.qualifiers.ApplicationContext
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
    @ApplicationContext private val context: Context,
    private val startActivityUseCase: StartActivityUseCase,
    private val getActiveActivityUseCase: GetActiveActivityUseCase,
    private val observeActivityUseCase: ObserveActivityUseCase,
    private val activityRepo: ActivityRepo,
) : ViewModel() {
    private val planId: Long = checkNotNull(savedStateHandle["planId"])
    private val _state = MutableStateFlow(TrackerUiState())
    val state: StateFlow<TrackerUiState> = _state.asStateFlow()

    private var activityJob: Job? = null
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
        val intent = Intent(context, TrackingService::class.java).apply {
            action = TrackingService.ACTION_START
            putExtra(TrackingService.EXTRA_SESSION_ID, activity.id)
        }
        runCatching { ContextCompat.startForegroundService(context, intent) }
            .onFailure { error ->
                _state.update { it.copy(error = error.message) }
            }
    }

    private fun sendServiceAction(action: String) {
        val intent = Intent(context, TrackingService::class.java).apply { this.action = action }
        context.startService(intent)
    }

    fun onLocationPermissionResult(granted: Boolean) {
        _state.update { it.copy(locationPermissionGranted = granted) }
        _state.value.activity?.let(::startServiceWhenReady)
    }

    fun onLocationServicesResult(enabled: Boolean) {
        _state.update { it.copy(locationServicesEnabled = enabled) }
        _state.value.activity?.let(::startServiceWhenReady)
    }

    fun showPermissionRationale() =
        _state.update { it.copy(showPermissionRationale = true) }

    fun dismissPermissionRationale() =
        _state.update { it.copy(showPermissionRationale = false) }

    fun startActivity() {
        if (!_state.value.allPermissionsGranted) {
            _state.update { it.copy(showPermissionRationale = true) }
            return
        }

        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            runCatching { startActivityUseCase(planId) }
                .onSuccess { id ->
                    observeActivity(id)
                    activityRepo.getActivityById(id)?.let(::startServiceWhenReady)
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

    fun clearError() = _state.update { it.copy(error = null) }

    override fun onCleared() {
        super.onCleared()
        activityJob?.cancel()
    }
}
