package com.you.plot.feature.settings.viewmodel

import androidx.lifecycle.ViewModel
import com.you.plot.core.common.entity.SportType
import com.you.plot.core.data.repos.PreferencesRepo
import com.you.plot.core.domain.entity.BeaconSetupPreferences
import com.you.plot.core.domain.repos.AccountRepo
import com.you.plot.feature.settings.utils.DEFAULT_SPEED_LIMITS
import com.you.plot.feature.settings.utils.SettingsUiState
import com.you.plot.feature.settings.utils.SportSpeedLimits
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val prefsRepo: PreferencesRepo,
    private val accountRepo: AccountRepo,
) : ViewModel() {

    private val _state = MutableStateFlow(
        SettingsUiState(
            themeMode = prefsRepo.appThemeMode,
            notificationsEnabled = prefsRepo.notificationsEnabled,
            distanceUnitMetric = prefsRepo.distanceUnitMetric,
            defaultSport = runCatching { SportType.valueOf(prefsRepo.defaultSport) }.getOrDefault(
                SportType.RUNNING
            ),
            usePaceForRunWalk = prefsRepo.usePaceForRunWalk,
            beaconSetupPreferences = prefsRepo.beaconSetupPreferences,
            sportSpeedLimits = DEFAULT_SPEED_LIMITS.mapValues { (sport, defaults) ->
                SportSpeedLimits(
                    minSpeed = prefsRepo.getSpeedMin(sport).takeIf { it > 0f } ?: defaults.minSpeed,
                    maxSpeed = prefsRepo.getSpeedMax(sport).takeIf { it > 0f } ?: defaults.maxSpeed,
                )
            },
        )
    )
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            accountRepo.loadAccount()
            accountRepo.observeAccount().collect { profile ->
                _state.update { it.copy(account = profile) }
            }
        }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        prefsRepo.notificationsEnabled = enabled
        _state.update { it.copy(notificationsEnabled = enabled) }
    }

    fun setDistanceUnitMetric(metric: Boolean) {
        prefsRepo.distanceUnitMetric = metric
        _state.update { it.copy(distanceUnitMetric = metric) }
    }

    fun setDefaultSport(sport: SportType) {
        prefsRepo.defaultSport = sport.name
        _state.update { it.copy(defaultSport = sport, showDefaultSportDialog = false) }
    }

    fun setUsePaceForRunWalk(pace: Boolean) {
        prefsRepo.usePaceForRunWalk = pace
        _state.update { it.copy(usePaceForRunWalk = pace) }
    }

    fun setBeaconSetupPreferences(preferences: BeaconSetupPreferences) {
        prefsRepo.beaconSetupPreferences = preferences
        _state.update { it.copy(beaconSetupPreferences = preferences) }
    }

    fun setSpeedLimit(sport: SportType, minSpeed: Float, maxSpeed: Float) {
        prefsRepo.setSpeedMin(sport, minSpeed)
        prefsRepo.setSpeedMax(sport, maxSpeed)
        _state.update {
            it.copy(
                sportSpeedLimits = it.sportSpeedLimits + (sport to SportSpeedLimits(
                    minSpeed,
                    maxSpeed
                ))
            )
        }
    }

    fun signIn(email: String, password: String) = accountAction {
        accountRepo.signIn(email, password)
    }

    fun signUp(email: String, password: String, displayName: String) = accountAction {
        val result = accountRepo.signUp(email, password, displayName)
        _state.update { it.copy(accountNoticeVisible = result.requiresEmailConfirmation) }
    }

    fun signInWithGoogle(idToken: String, nonce: String?) = accountAction {
        accountRepo.signInWithGoogle(idToken, nonce)
    }

    fun setDisplayName(displayName: String) = accountAction {
        accountRepo.setDisplayName(displayName)
    }

    fun signOut() = accountAction { accountRepo.signOut() }
    fun deleteAccount() = accountAction { accountRepo.deleteAccount() }
    fun accountAuthenticationFailed() = _state.update { it.copy(accountErrorVisible = true) }
    fun dismissAccountFeedback() = _state.update {
        it.copy(accountErrorVisible = false, accountNoticeVisible = false)
    }

    private fun accountAction(action: suspend () -> Unit) = viewModelScope.launch {
        _state.update { it.copy(accountBusy = true, accountErrorVisible = false, accountNoticeVisible = false) }
        try {
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            _state.update { it.copy(accountErrorVisible = true) }
        } finally {
            _state.update { it.copy(accountBusy = false) }
        }
    }

    fun showDefaultSportDialog() = _state.update { it.copy(showDefaultSportDialog = true) }
    fun dismissDefaultSportDialog() = _state.update { it.copy(showDefaultSportDialog = false) }
    fun showSpeedEditor(sport: SportType) = _state.update { it.copy(editingSpeedSport = sport) }
    fun dismissSpeedEditor() = _state.update { it.copy(editingSpeedSport = null) }
}
