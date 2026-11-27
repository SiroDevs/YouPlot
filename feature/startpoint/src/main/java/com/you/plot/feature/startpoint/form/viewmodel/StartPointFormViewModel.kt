package com.you.plot.feature.startpoint.form.viewmodel

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.you.plot.core.common.entity.LatLng
import com.you.plot.core.data.repos.PlotterRepo
import com.you.plot.core.data.service.CurrentLocationResolver
import com.you.plot.core.domain.entity.StartPoint
import com.you.plot.core.domain.entity.WaypointSearchResult
import com.you.plot.core.domain.usecase.startpoint.GetStartPointByIdUseCase
import com.you.plot.core.domain.usecase.startpoint.SaveStartPointUseCase
import com.you.plot.feature.startpoint.R
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class StartPointFormUiState(
    val id: Long = 0L,
    val query: String = "",
    val results: List<WaypointSearchResult> = emptyList(),
    val isSearching: Boolean = false,
    val isReverseGeocoding: Boolean = false,
    val countryCode: String = "ke",
    val position: LatLng? = null,
    val name: String = "",
    val isPrivate: Boolean = false,
    val privacyRadiusM: Int = DEFAULT_PRIVACY_RADIUS_METERS,
    val isSaving: Boolean = false,
    val savedId: Long? = null,
    val needsLocationPermission: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class StartPointFormViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val plotterRepo: PlotterRepo,
    private val saveStartPoint: SaveStartPointUseCase,
    private val getById: GetStartPointByIdUseCase,
    private val currentLocationResolver: CurrentLocationResolver,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(StartPointFormUiState())
    val state: StateFlow<StartPointFormUiState> = _state.asStateFlow()
    private var searchJob: Job? = null

    init {
        val editingId = savedStateHandle.get<Long>("startPointId") ?: 0L
        if (editingId > 0L) viewModelScope.launch {
            val existing = getById(editingId) ?: return@launch
            _state.update {
                it.copy(
                    id = existing.id,
                    name = existing.name,
                    isPrivate = existing.isPrivate,
                    privacyRadiusM = existing.privacyRadiusM,
                    position = existing.position,
                    query = existing.name,
                    countryCode = existing.countryCode.ifBlank { "ke" },
                )
            }
        }
    }

    fun setCountryCode(code: String) = _state.update { it.copy(countryCode = code) }
    fun setName(name: String) = _state.update { it.copy(name = name) }
    // Toggles device-only hiding around this saved location.
    fun setPrivate(enabled: Boolean) = _state.update { currentState ->
        currentState.copy(isPrivate = enabled)
    }

    // Updates the protected radius in meters.
    fun setPrivacyRadius(meters: Int) = _state.update { currentState ->
        currentState.copy(privacyRadiusM = meters.coerceIn(MIN_PRIVACY_RADIUS_METERS, MAX_PRIVACY_RADIUS_METERS))
    }
    fun clearError() = _state.update { it.copy(error = null) }
    fun clearNeedsPermission() = _state.update { it.copy(needsLocationPermission = false) }

    fun onQryClear() {
        _state.update { it.copy(query = "", results = emptyList()) }
        searchJob?.cancel()
    }

    fun onSearch(query: String) {
        _state.update { it.copy(query = query, results = emptyList()) }
        if (query.length < 3) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(400)
            _state.update { it.copy(isSearching = true) }
            val cc = _state.value.countryCode
            val results = if (cc.isNotBlank())
                plotterRepo.searchLocationsWithCountry(query, cc)
            else plotterRepo.searchLocations(query)
            _state.update { it.copy(isSearching = false, results = results) }
        }
    }

    fun onResultSelected(result: WaypointSearchResult) {
        _state.update {
            it.copy(
                position = result.latLng,
                name = result.displayName.substringBefore(",").trim(),
                query = result.displayName,
                results = emptyList(),
            )
        }
    }

    fun onMapTap(latLng: LatLng) {
        _state.update { it.copy(position = latLng, isReverseGeocoding = true) }
        viewModelScope.launch {
            val name = withContext(Dispatchers.IO) {
                plotterRepo.reverseGeocode(latLng) ?: plotterRepo.resolveAreaLabel(latLng)
            }
            _state.update { it.copy(name = name, query = name, isReverseGeocoding = false) }
        }
    }

    @SuppressLint("MissingPermission")
    fun onUseMyLocation() {
        if (!hasLocationPermission()) {
            _state.update { it.copy(needsLocationPermission = true) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isSearching = true) }
            val latLng = currentLocationResolver.resolve()
            if (latLng == null) {
                _state.update { it.copy(isSearching = false, error = context.getString(R.string.start_point_location_unavailable)) }
                return@launch
            }
            _state.update { it.copy(isReverseGeocoding = true) }
            val geocodedName = withContext(Dispatchers.IO) { plotterRepo.reverseGeocode(latLng) }
                ?: plotterRepo.resolveAreaLabel(latLng)
            _state.update {
                it.copy(
                    isSearching = false, isReverseGeocoding = false,
                    position = latLng, name = geocodedName, query = geocodedName,
                )
            }
        }
    }

    fun onPermissionResult(granted: Boolean) {
        _state.update { it.copy(needsLocationPermission = false) }
        if (granted) onUseMyLocation()
        else _state.update { it.copy(error = context.getString(R.string.start_point_location_permission_denied)) }
    }

    fun save() {
        val s = _state.value
        val pos = s.position ?: run {
            _state.update { it.copy(error = context.getString(R.string.start_point_pick_location)) }; return
        }
        if (s.name.isBlank()) {
            _state.update { it.copy(error = context.getString(R.string.start_point_name_required)) }; return
        }
        _state.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            runCatching {
                saveStartPoint(
                    StartPoint(
                        id = s.id,
                        name = s.name,
                        position = pos,
                        countryCode = s.countryCode,
                        isPrivate = s.isPrivate,
                        privacyRadiusM = s.privacyRadiusM,
                    )
                )
            }.onSuccess { id -> _state.update { it.copy(isSaving = false, savedId = id) } }
                .onFailure {
                    _state.update { it.copy(isSaving = false, error = context.getString(R.string.start_point_save_failed)) }
                }
        }
    }

    private fun hasLocationPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
}

private const val DEFAULT_PRIVACY_RADIUS_METERS = 500
private const val MIN_PRIVACY_RADIUS_METERS = 100
private const val MAX_PRIVACY_RADIUS_METERS = 2_000
