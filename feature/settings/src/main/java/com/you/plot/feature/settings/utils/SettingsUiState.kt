package com.you.plot.feature.settings.utils

import com.you.plot.core.common.entity.SportType
import com.you.plot.core.data.repos.ThemeMode
import com.you.plot.core.domain.entity.BeaconSetupPreferences
import com.you.plot.core.domain.entity.AccountProfile

data class SportSpeedLimits(
    val minSpeed: Float,
    val maxSpeed: Float,
)

val DEFAULT_SPEED_LIMITS = mapOf(
    SportType.RUNNING to SportSpeedLimits(3f, 30f),
    SportType.CYCLING to SportSpeedLimits(5f, 75f),
    SportType.HIKING  to SportSpeedLimits(2f, 12f),
    SportType.WALKING to SportSpeedLimits(1f, 12f),
)

data class SettingsUiState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val notificationsEnabled: Boolean = true,
    val distanceUnitMetric: Boolean = true,
    val defaultSport: SportType = SportType.RUNNING,
    val showThemeDialog: Boolean = false,
    val showDefaultSportDialog: Boolean = false,
    val usePaceForRunWalk: Boolean = true,
    val sportSpeedLimits: Map<SportType, SportSpeedLimits> = DEFAULT_SPEED_LIMITS,
    val editingSpeedSport: SportType? = null,
    val beaconSetupPreferences: BeaconSetupPreferences = BeaconSetupPreferences(),
    val account: AccountProfile? = null,
    val accountBusy: Boolean = false,
    val accountErrorVisible: Boolean = false,
    val accountNoticeVisible: Boolean = false,
)
