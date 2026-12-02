package com.you.plot.feature.settings.view.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.you.plot.core.common.utils.AppConstants
import com.you.plot.core.ui.action.ToggleItem
import com.you.plot.core.ui.general.InfoItem
import com.you.plot.core.ui.general.InfoSection
import com.you.plot.feature.settings.R
import com.you.plot.feature.settings.utils.SettingsUiState

// Groups account, notification, and app settings sections.
@Composable
fun SettingsFooterSections(
    state: SettingsUiState,
    onRequestEmailCode: (String) -> Unit,
    onVerifyEmailCode: (String, String) -> Unit,
    onGoogleSignIn: (String, String?) -> Unit,
    requestGoogleIdToken: suspend () -> Pair<String, String?>,
    onSetDisplayName: (String) -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit,
    onAuthFailure: () -> Unit,
    onDismissAccountFeedback: () -> Unit,
    onNotificationsChanged: (Boolean) -> Unit,
) {
    AccountSettingsSection(
        state = state,
        onRequestEmailCode = onRequestEmailCode,
        onVerifyEmailCode = onVerifyEmailCode,
        onGoogleSignIn = onGoogleSignIn,
        requestGoogleIdToken = requestGoogleIdToken,
        onSetDisplayName = onSetDisplayName,
        onSignOut = onSignOut,
        onDeleteAccount = onDeleteAccount,
        onAuthFailure = onAuthFailure,
        onDismissAccountFeedback = onDismissAccountFeedback,
    )
    InfoSection(stringResource(R.string.settings_notifications)) {
        ToggleItem(
            icon = Icons.Default.Notifications,
            title = stringResource(R.string.settings_plan_reminders),
            subtitle = stringResource(R.string.settings_plan_reminders_summary),
            checked = state.notificationsEnabled,
            onCheckedChange = onNotificationsChanged,
        )
    }
    InfoSection(stringResource(R.string.settings_app)) {
        InfoItem(
            icon = Icons.Default.Info,
            title = stringResource(R.string.settings_version),
            value = AppConstants.APP_VERSION,
        )
    }
}
