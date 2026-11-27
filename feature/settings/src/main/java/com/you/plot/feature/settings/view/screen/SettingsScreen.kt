package com.you.plot.feature.settings.view.screen

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.you.plot.core.common.entity.SportType
import com.you.plot.core.common.utils.AppConstants
import com.you.plot.core.data.repos.ThemeRepo
import com.you.plot.core.designsystem.theme.ThemeSelectorDialog
import com.you.plot.core.designsystem.theme.themeName
import com.you.plot.core.ui.action.AppTopBar
import com.you.plot.core.ui.action.ToggleItem
import com.you.plot.core.ui.dialog.PickerDialog
import com.you.plot.core.ui.beacon.BeaconSetupDialog
import com.you.plot.core.ui.general.InfoDivider
import com.you.plot.core.ui.general.InfoItem
import com.you.plot.core.ui.general.InfoSection
import com.you.plot.core.ui.general.ValueItem
import com.you.plot.feature.settings.R
import com.you.plot.feature.settings.view.components.SpeedLimitDialog
import com.you.plot.feature.settings.viewmodel.SettingsViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    themeRepo: ThemeRepo,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val theme = themeRepo.selectedTheme
    var showThemeDialog by remember { mutableStateOf(false) }
    var showBeaconSetupDialog by remember { mutableStateOf(false) }

    if (showThemeDialog) {
        ThemeSelectorDialog(
            current = theme, onDismiss = { showThemeDialog = false },
            onThemeSelected = { themeRepo.setTheme(it); showThemeDialog = false })
    }
    if (state.showDefaultSportDialog) {
        PickerDialog(
            title = stringResource(R.string.settings_default_sport),
            options = SportType.entries.map { sport ->
                sport to stringResource(sportLabel(sport))
            },
            selected = state.defaultSport,
            onDismiss = viewModel::dismissDefaultSportDialog,
            onConfirm = viewModel::setDefaultSport,
        )
    }
    if (showBeaconSetupDialog) {
        BeaconSetupDialog(
            initialPreferences = state.beaconSetupPreferences,
            isLoading = false,
            confirmLabel = R.string.settings_beacon_save,
            onDismiss = { showBeaconSetupDialog = false },
            onConfirm = { preferences ->
                viewModel.setBeaconSetupPreferences(preferences)
                showBeaconSetupDialog = false
            },
        )
    }
    // Speed limit editor dialog
    state.editingSpeedSport?.let { sport ->
        val limits = state.sportSpeedLimits[sport] ?: return@let
        SpeedLimitDialog(
            sport = sport,
            limits = limits,
            usePace = state.usePaceForRunWalk && (sport == SportType.RUNNING || sport == SportType.WALKING),
            onDismiss = viewModel::dismissSpeedEditor,
            onSave = { min, max ->
                viewModel.setSpeedLimit(
                    sport,
                    min,
                    max
                ); viewModel.dismissSpeedEditor()
            },
        )
    }

    Scaffold(
        topBar = { AppTopBar(title = stringResource(R.string.settings_title), showGoBack = true, onNavIconClick = onBack) },
    ) { padding ->
        Column(Modifier
            .fillMaxSize()
            .padding(padding)
            .verticalScroll(rememberScrollState())) {

            InfoSection(stringResource(R.string.settings_appearance)) {
                ValueItem(
                    icon = Icons.Default.Palette, title = stringResource(R.string.settings_theme),
                    value = themeName(state.themeMode), onClick = { showThemeDialog = true })
            }

            InfoSection(stringResource(R.string.settings_activity)) {
                ValueItem(
                    icon = Icons.Default.DirectionsRun, title = stringResource(R.string.settings_default_sport),
                    value = stringResource(sportLabel(state.defaultSport)),
                    onClick = viewModel::showDefaultSportDialog
                )
                InfoDivider()
                ToggleItem(
                    icon = Icons.Default.Straighten,
                    title = stringResource(R.string.settings_distance_unit),
                    subtitle = stringResource(if (state.distanceUnitMetric) R.string.settings_kilometres else R.string.settings_miles),
                    checked = state.distanceUnitMetric,
                    onCheckedChange = viewModel::setDistanceUnitMetric
                )
                InfoDivider()
                ToggleItem(
                    icon = Icons.Default.Speed,
                    title = stringResource(R.string.settings_pace_for_run_walk),
                    subtitle = stringResource(if (state.usePaceForRunWalk) R.string.settings_pace_display else R.string.settings_speed_display),
                    checked = state.usePaceForRunWalk,
                    onCheckedChange = viewModel::setUsePaceForRunWalk
                )
            }

            InfoSection(stringResource(R.string.settings_speed_limits)) {
                Text(
                    stringResource(R.string.settings_speed_limits_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                SportType.entries.forEachIndexed { index, sport ->
                    val limits = state.sportSpeedLimits[sport]
                    val usePace =
                        state.usePaceForRunWalk && (sport == SportType.RUNNING || sport == SportType.WALKING)
                    ValueItem(
                        icon = sport.settingsIcon,
                        title = stringResource(sportLabel(sport)),
                        value = if (limits != null) {
                            if (usePace) stringResource(
                                R.string.settings_pace_range,
                                speedToPaceStr(limits.minSpeed),
                                speedToPaceStr(limits.maxSpeed),
                            ) else stringResource(
                                R.string.settings_speed_range,
                                limits.minSpeed.toInt(),
                                limits.maxSpeed.toInt(),
                            )
                        } else stringResource(R.string.settings_default_value),
                        onClick = { viewModel.showSpeedEditor(sport) },
                    )
                    if (index < SportType.entries.lastIndex) InfoDivider()
                }
            }

            InfoSection(stringResource(R.string.settings_live_sharing)) {
                val alias = state.beaconSetupPreferences.alias.ifBlank {
                    stringResource(R.string.settings_beacon_name_not_set)
                }
                ValueItem(
                    icon = Icons.Default.Info,
                    title = stringResource(R.string.settings_live_sharing_defaults),
                    value = stringResource(
                        R.string.settings_beacon_summary,
                        alias,
                        state.beaconSetupPreferences.expiresInHours,
                    ),
                    onClick = { showBeaconSetupDialog = true },
                )
            }

            InfoSection(stringResource(R.string.settings_notifications)) {
                ToggleItem(
                    icon = Icons.Default.Notifications, title = stringResource(R.string.settings_plan_reminders),
                    subtitle = stringResource(R.string.settings_plan_reminders_summary),
                    checked = state.notificationsEnabled,
                    onCheckedChange = viewModel::setNotificationsEnabled
                )
            }

            InfoSection(stringResource(R.string.settings_app)) {
                InfoItem(
                    icon = Icons.Default.Info,
                    title = stringResource(R.string.settings_version),
                    value = AppConstants.APP_VERSION
                )
            }

            Spacer(Modifier.height(32.dp))
        }
    }
}
