package com.you.plot.feature.dashboard.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.you.plot.core.domain.usecase.plan.GetAllPlansUseCase
import com.you.plot.core.domain.usecase.route.GetAllRoutesUseCase
import com.you.plot.core.domain.usecase.tracker.ObserveBeaconDashboardUseCase
import com.you.plot.core.domain.usecase.tracker.DeleteBeaconUseCase
import com.you.plot.core.domain.usecase.tracker.EndBeaconUseCase
import com.you.plot.feature.dashboard.dashboard.utils.DashboardUiState
import com.you.plot.feature.dashboard.dashboard.utils.PlanFilter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

@HiltViewModel
class DashboardViewModel @Inject constructor(
    getAllRoutesUseCase: GetAllRoutesUseCase,
    getAllPlansUseCase: GetAllPlansUseCase,
    observeBeaconDashboardUseCase: ObserveBeaconDashboardUseCase,
    private val endBeaconUseCase: EndBeaconUseCase,
    private val deleteBeaconUseCase: DeleteBeaconUseCase,
) : ViewModel() {

    private val _state = MutableStateFlow(DashboardUiState())
    val state: StateFlow<DashboardUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                getAllRoutesUseCase(),
                getAllPlansUseCase(),
                observeBeaconDashboardUseCase(),
            ) { routes, plans, beacons ->
                DashboardUiState(
                    recentRoutes = routes.sortedByDescending { it.createdAt }.take(5),
                    plans = plans.sortedByDescending { it.startDate },
                    routesById = routes.associateBy { it.id },
                    beacons = beacons,
                    planFilter = _state.value.planFilter,
                    isLoading = false,
                )
            }.collect { newState ->
                _state.update { current ->
                    newState.copy(
                        planFilter = current.planFilter,
                        beaconActionActivityId = current.beaconActionActivityId,
                        beaconActionFailed = current.beaconActionFailed,
                    )
                }
            }
        }
    }

    fun setPlanFilter(filter: PlanFilter) = _state.update { it.copy(planFilter = filter) }

    // Stops live sharing while retaining the replay for the normal window.
    fun stopBeacon(activityId: Long, retentionHours: Int) = runBeaconAction(activityId) {
        endBeaconUseCase(activityId, retentionHours)
    }

    // Deletes the remote link and local credentials after owner confirmation.
    fun deleteBeacon(activityId: Long) = runBeaconAction(activityId) {
        deleteBeaconUseCase(activityId)
    }

    // Runs one dashboard beacon action and reports failures in the UI state.
    private fun runBeaconAction(activityId: Long, action: suspend () -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(beaconActionActivityId = activityId, beaconActionFailed = false) }
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _state.update { it.copy(beaconActionFailed = true) }
            } finally {
                _state.update { it.copy(beaconActionActivityId = null) }
            }
        }
    }

    // Clears the message after the owner dismisses an action failure.
    fun clearBeaconActionError() = _state.update { it.copy(beaconActionFailed = false) }
}
