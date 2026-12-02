package com.you.plot.feature.dashboard.view.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.PinDrop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.you.plot.feature.dashboard.R
import com.you.plot.core.ui.action.AppTopBar
import com.you.plot.feature.dashboard.dashboard.utils.DashboardUiState
import com.you.plot.feature.dashboard.dashboard.utils.PlanFilter
import com.you.plot.feature.dashboard.view.components.DashboardFab
import com.you.plot.feature.dashboard.view.components.DashboardPlanItem
import com.you.plot.feature.dashboard.view.components.DashboardSectionHeader
import com.you.plot.feature.dashboard.view.components.EmptyDashboard
import com.you.plot.feature.dashboard.view.components.PlanFilterRow
import com.you.plot.feature.dashboard.view.components.RecentRoutesRow
import com.you.plot.feature.dashboard.view.components.DashboardBeaconSection
import com.you.plot.feature.dashboard.view.components.DashboardLoadingSkeleton

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardContent(
    state: DashboardUiState,
    onPlotRoute: () -> Unit,
    onViewAllRoutes: () -> Unit,
    onViewAllPlans: () -> Unit,
    onRouteClick: (Long) -> Unit,
    onCreatePlan: () -> Unit,
    onPlanClick: (Long) -> Unit,
    onStartTracking: (Long) -> Unit,
    onSettings: () -> Unit,
    onAbout: () -> Unit,
    onHelpFeedback: () -> Unit,
    onSetPlanFilter: (PlanFilter) -> Unit,
    onStartPoints: () -> Unit = {},
    onTrashBin: () -> Unit = {},
    onWatchBeacon: () -> Unit = {},
    onStopBeacon: (Long, Int) -> Unit = { _, _ -> },
    onDeleteBeacon: (Long) -> Unit = {},
    onDismissBeaconError: () -> Unit = {},
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var fabExpanded by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            AppTopBar(
                title = stringResource(R.string.dashboard_app_name),
                actions = {
                    IconButton(onClick = onStartPoints) {
                        Icon(Icons.Outlined.PinDrop, contentDescription = stringResource(R.string.dashboard_start_points))
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.dashboard_more_options))
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.dashboard_settings)) },
                                onClick = { menuExpanded = false; onSettings() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.dashboard_trash_bin)) },
                                onClick = { menuExpanded = false; onTrashBin() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.dashboard_watch_beacon)) },
                                onClick = { menuExpanded = false; onWatchBeacon() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.dashboard_about)) },
                                onClick = { menuExpanded = false; onAbout() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.dashboard_help_feedback)) },
                                onClick = { menuExpanded = false; onHelpFeedback() },
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (!state.isEmpty && !state.isLoading) {
                DashboardFab(
                    expanded = fabExpanded,
                    onExpandedChange = { fabExpanded = it },
                    onPlotRoute = onPlotRoute,
                    onCreatePlan = onCreatePlan,
                )
            }
        },
    ) { padding ->

        if (state.isLoading) {
            DashboardLoadingSkeleton(Modifier.fillMaxSize().padding(padding))
            return@Scaffold
        }

        if (state.isEmpty) {
            EmptyDashboard(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                onGetStarted = onPlotRoute,
            )
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (state.beacons.isNotEmpty()) {
                item {
                    DashboardBeaconSection(
                        items = state.beacons,
                        routesById = state.routesById,
                        actionActivityId = state.beaconActionActivityId,
                        actionFailed = state.beaconActionFailed,
                        onStop = onStopBeacon,
                        onDelete = onDeleteBeacon,
                        onDismissError = onDismissBeaconError,
                    )
                }
            }
            if (state.recentRoutes.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(8.dp))
                    DashboardSectionHeader(
                        title = stringResource(R.string.dashboard_recent_routes),
                        actionLabel = stringResource(R.string.dashboard_view_all),
                        onAction = onViewAllRoutes,
                    )
                }
                item {
                    RecentRoutesRow(
                        routes = state.recentRoutes,
                        onRouteClick = onRouteClick,
                    )
                    Spacer(Modifier.height(16.dp))
                }
            }

            item {
                DashboardSectionHeader(
                    title = stringResource(R.string.dashboard_plans),
                    actionLabel = stringResource(R.string.dashboard_view_all),
                    onAction = onViewAllPlans,
                )
                PlanFilterRow(
                    selected = state.planFilter,
                    onSelect = onSetPlanFilter,
                )
                Spacer(Modifier.height(4.dp))
            }

            if (state.filteredPlans.isEmpty()) {
                item {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            when (state.planFilter) {
                                PlanFilter.UPCOMING -> stringResource(R.string.dashboard_no_upcoming_plans)
                                PlanFilter.PAST -> stringResource(R.string.dashboard_no_past_plans)
                                else -> stringResource(R.string.dashboard_no_plans)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                items(state.filteredPlans, key = { it.id }) { plan ->
                    DashboardPlanItem(
                        plan = plan,
                        sportType = state.routesById[plan.routeId]?.sportType,
                        onClick = { onPlanClick(plan.id) },
                        onStartTracking = { onStartTracking(plan.id) },
                    )
                }
            }

            item { Spacer(Modifier.height(88.dp)) }
        }
    }
}
