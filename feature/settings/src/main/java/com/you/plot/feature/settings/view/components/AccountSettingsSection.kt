package com.you.plot.feature.settings.view.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.you.plot.core.ui.general.InfoItem
import com.you.plot.core.ui.general.InfoNavItem
import com.you.plot.core.ui.general.InfoSection
import com.you.plot.feature.settings.R
import com.you.plot.feature.settings.utils.SettingsUiState

// Shows the signed-in account controls and the passwordless sign-in dialog.
@Composable
fun AccountSettingsSection(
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
) {
    var showAccessDialog by rememberSaveable { mutableStateOf(false) }
    var showNameDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.account) {
        if (state.account != null) showAccessDialog = false
        if (state.account == null) {
            showNameDialog = false
            showDeleteDialog = false
        }
    }
    InfoSection(stringResource(R.string.settings_account)) {
        val profile = state.account
        if (profile == null) {
            InfoNavItem(
                icon = Icons.Default.AccountCircle,
                title = stringResource(R.string.settings_account_sign_in),
                subtitle = stringResource(R.string.settings_account_signed_out),
                onClick = { showAccessDialog = true },
            )
        } else {
            InfoItem(icon = Icons.Default.AccountCircle, title = profile.displayName, value = profile.email)
            TextButton(onClick = { showNameDialog = true }, enabled = !state.accountBusy) {
                Text(stringResource(R.string.settings_account_change_name))
            }
            TextButton(onClick = onSignOut, enabled = !state.accountBusy) {
                Text(stringResource(R.string.settings_account_sign_out))
            }
            TextButton(onClick = { showDeleteDialog = true }, enabled = !state.accountBusy) {
                Text(stringResource(R.string.settings_account_delete), color = MaterialTheme.colorScheme.error)
            }
        }
        if (state.accountErrorVisible) {
            Text(stringResource(R.string.settings_account_error), color = MaterialTheme.colorScheme.error)
        }
    }
    if (showAccessDialog) AccountAccessDialog(
        busy = state.accountBusy,
        showError = state.accountErrorVisible,
        codeEmail = state.accountCodeEmail,
        onDismiss = { showAccessDialog = false; onDismissAccountFeedback() },
        onRequestEmailCode = onRequestEmailCode,
        onVerifyEmailCode = onVerifyEmailCode,
        onGoogleSignIn = onGoogleSignIn,
        requestGoogleIdToken = requestGoogleIdToken,
        onAuthFailure = onAuthFailure,
        onChangeEmail = onDismissAccountFeedback,
    )
    if (showNameDialog) DisplayNameDialog(
        initialName = state.account?.displayName.orEmpty(),
        busy = state.accountBusy,
        onDismiss = { showNameDialog = false },
        onSave = onSetDisplayName,
    )
    if (showDeleteDialog) AlertDialog(
        onDismissRequest = { showDeleteDialog = false },
        title = { Text(stringResource(R.string.settings_account_delete_title)) },
        text = { Text(stringResource(R.string.settings_account_delete_message)) },
        confirmButton = {
            TextButton(onClick = onDeleteAccount, enabled = !state.accountBusy) {
                Text(stringResource(R.string.settings_account_confirm_delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = { showDeleteDialog = false }) {
                Text(stringResource(R.string.settings_account_cancel))
            }
        },
    )
}

// Edits the display name attached to an authenticated YouPlot account.
@Composable
private fun DisplayNameDialog(
    initialName: String,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var name by rememberSaveable(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_account_change_name)) },
        text = { AccountTextField(name, { name = it }, R.string.settings_account_name) },
        confirmButton = {
            Button(
                onClick = { onSave(name); onDismiss() },
                enabled = !busy,
                shape = RoundedCornerShape(3.dp),
            ) { Text(stringResource(R.string.settings_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) }
        },
    )
}
