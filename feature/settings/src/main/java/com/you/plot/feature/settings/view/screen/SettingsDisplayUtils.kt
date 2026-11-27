package com.you.plot.feature.settings.view.screen

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.ui.graphics.vector.ImageVector
import com.you.plot.core.common.entity.SportType
import com.you.plot.feature.settings.R

// Converts a speed value to the pace format used by running and walking settings.
fun speedToPaceStr(speed: Float): String {
    if (speed <= 0f) return "–"
    val secondsPerKm = 3600f / speed
    val minutes = (secondsPerKm / 60).toInt()
    val seconds = (secondsPerKm % 60).toInt()
    return "%d:%02d".format(minutes, seconds)
}

// Resolves a sport's localized display name.
fun sportLabel(sport: SportType): Int = when (sport) {
    SportType.RUNNING -> R.string.settings_sport_running
    SportType.CYCLING -> R.string.settings_sport_cycling
    SportType.HIKING -> R.string.settings_sport_hiking
    SportType.WALKING -> R.string.settings_sport_walking
}

// Resolves a sport's existing settings icon.
val SportType.settingsIcon: ImageVector
    get() = when (this) {
        SportType.RUNNING -> Icons.Default.DirectionsRun
        SportType.CYCLING -> Icons.Default.DirectionsBike
        SportType.HIKING -> Icons.Default.TrendingUp
        SportType.WALKING -> Icons.Default.DirectionsWalk
    }
