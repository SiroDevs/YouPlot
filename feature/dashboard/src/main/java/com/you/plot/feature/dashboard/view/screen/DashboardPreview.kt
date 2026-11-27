package com.you.plot.feature.dashboard.view.screen

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.you.plot.core.data.sample.samplePlans
import com.you.plot.core.data.sample.sampleRoutes
import com.you.plot.core.designsystem.theme.AppTheme
import com.you.plot.feature.dashboard.dashboard.utils.DashboardUiState
import com.you.plot.feature.dashboard.dashboard.utils.PlanFilter

// Previews the dashboard using sample routes and plans.
@Preview(showBackground = true)
@Composable
private fun DashboardScreenPreview() {
    AppTheme {
        DashboardContent(
            state = DashboardUiState(
                recentRoutes = sampleRoutes,
                plans = samplePlans,
                planFilter = PlanFilter.ALL,
                isLoading = false,
            ),
            onPlotRoute = {},
            onViewAllRoutes = {},
            onViewAllPlans = {},
            onRouteClick = {},
            onCreatePlan = {},
            onPlanClick = {},
            onStartTracking = {},
            onSettings = {},
            onAbout = {},
            onHelpFeedback = {},
            onSetPlanFilter = {},
        )
    }
}
