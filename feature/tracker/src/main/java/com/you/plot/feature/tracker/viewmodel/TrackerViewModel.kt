package com.you.plot.feature.tracker.viewmodel

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.you.plot.core.common.entity.ActivityStatus
import com.you.plot.core.common.entity.LatLng
import com.you.plot.core.domain.entity.ActivityActivity
import com.you.plot.core.domain.entity.WaypointProgress
import com.you.plot.core.domain.repos.ActivityRepo
import com.you.plot.core.domain.usecase.tracker.GetActiveActivityUseCase
import com.you.plot.core.domain.usecase.tracker.ObserveActivityUseCase
import com.you.plot.core.domain.usecase.tracker.StartActivityUseCase
import com.you.plot.feature.tracker.service.StopVerifier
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

    private var activityId = 0L
    private var activityJob: Job? = null
    private val stopVerifier = StopVerifier()

    init {
        loadOrCreateActivity()
    }

    private fun loadOrCreateActivity() {
        viewModelScope.launch {
            val existing = getActiveActivityUseCase()
            if (existing != null && existing.planId == planId) {
                activityId = existing.id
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
                val previousLocation = _state.value.activity?.currentLocation
                val visibleActivity = activity?.takeUnless { it.status == ActivityStatus.COMPLETED }
                _state.update { it.copy(activity = visibleActivity, isLoading = false) }
                checkWaypointStopReminder(visibleActivity)

                val location = visibleActivity?.currentLocation
                if (location != null && location != previousLocation) {
                    processStopVerification(location)
                }
            }
        }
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
                    activityId = id
                    observeActivity(id)
                    activityRepo.getActivityById(id)?.let(::startServiceWhenReady)
                }
                .onFailure { error ->
                    _state.update { it.copy(isLoading = false, error = error.message) }
                }
        }
    }

    private fun processStopVerification(location: LatLng) {
        val advance = stopVerifier.advance(location)
        when (advance.outcome) {
            StopVerifier.Outcome.SKIPPED -> markWaypointSkipped(advance.waypoint)
            StopVerifier.Outcome.CONFIRMED -> _state.update { it.copy(pendingStopWaypoint = null) }
            StopVerifier.Outcome.ONGOING -> Unit
        }
    }

    private fun markWaypointSkipped(waypoint: WaypointProgress?) {
        val target = waypoint ?: return
        viewModelScope.launch {
            val current = activityRepo.getActivityById(activityId) ?: return@launch
            val updated = current.copy(
                waypointProgress = current.waypointProgress.map { progress ->
                    if (progress.waypoint.id == target.waypoint.id) {
                        progress.copy(wasSkipped = true)
                    } else {
                        progress
                    }
                },
            )
            activityRepo.updateActivity(updated)
            _state.update { it.copy(pendingStopWaypoint = null) }
        }
    }

    private fun checkWaypointStopReminder(activity: ActivityActivity?) {
        if (_state.value.showFullScreenStopReminder) return
        val pendingId = _state.value.pendingStopWaypoint?.waypoint?.id
        val arrived = activity?.waypointProgress?.firstOrNull { progress ->
            progress.isReached &&
                !progress.wasSkipped &&
                progress.waypoint.isStopPlanned &&
                progress.waypoint.id != pendingId
        }
        if (arrived != null) {
            _state.update {
                it.copy(
                    pendingStopWaypoint = arrived,
                    showFullScreenStopReminder = true,
                )
            }
        }
    }

    fun onStopAcknowledged() {
        val waypoint = _state.value.pendingStopWaypoint ?: return
        stopVerifier.begin(waypoint, _state.value.activity?.currentLocation)
        _state.update { it.copy(showFullScreenStopReminder = false) }
    }

    fun onStopIgnored() {
        _state.update {
            it.copy(
                pendingStopWaypoint = null,
                showFullScreenStopReminder = false,
            )
        }
        stopVerifier.cancel()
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
