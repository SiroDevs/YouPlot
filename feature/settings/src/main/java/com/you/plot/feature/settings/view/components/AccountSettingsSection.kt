package com.you.plot.feature.settings.view.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.you.plot.core.ui.general.InfoItem
import com.you.plot.core.ui.general.InfoNavItem
import com.you.plot.core.ui.general.InfoSection
import com.you.plot.feature.settings.R
import com.you.plot.feature.settings.utils.SettingsUiState
import kotlinx.coroutines.launch

// Shows account access, display name, sign-out, and deletion actions.
@Composable
fun AccountSettingsSection(
    state: SettingsUiState,
    onSignIn: (String, String) -> Unit,
    onSignUp: (String, String, String) -> Unit,
    onGoogleSignIn: (String, String?) -> Unit,
    requestGoogleIdToken: suspend () -> Pair<String, String?>,
    onSetDisplayName: (String) -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit,
    onAuthFailure: () -> Unit,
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
        if (state.accountErrorVisible) Text(
            stringResource(R.string.settings_account_error),
            color = MaterialTheme.colorScheme.error,
        )
    }
    if (showAccessDialog) AccountAccessDialog(
        busy = state.accountBusy,
        showError = state.accountErrorVisible,
        showNotice = state.accountNoticeVisible,
        onDismiss = { showAccessDialog = false },
        onSignIn = onSignIn,
        onSignUp = onSignUp,
        onGoogleSignIn = onGoogleSignIn,
        requestGoogleIdToken = requestGoogleIdToken,
        onAuthFailure = onAuthFailure,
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

@Composable
private fun AccountAccessDialog(
    busy: Boolean,
    showError: Boolean,
    showNotice: Boolean,
    onDismiss: () -> Unit,
    onSignIn: (String, String) -> Unit,
    onSignUp: (String, String, String) -> Unit,
    onGoogleSignIn: (String, String?) -> Unit,
    requestGoogleIdToken: suspend () -> Pair<String, String?>,
    onAuthFailure: () -> Unit,
) {
    var isSignUp by rememberSaveable { mutableStateOf(false) }
    var displayName by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var googleBusy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_account)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isSignUp) AccountTextField(displayName, { displayName = it }, R.string.settings_account_name)
                AccountTextField(email, { email = it }, R.string.settings_account_email)
                AccountTextField(password, { password = it }, R.string.settings_account_password, password = true)
                if (showError) Text(stringResource(R.string.settings_account_error), color = MaterialTheme.colorScheme.error)
                if (showNotice) Text(stringResource(R.string.settings_account_check_email))
                TextButton(onClick = { isSignUp = !isSignUp }, enabled = !busy && !googleBusy) {
                    Text(stringResource(if (isSignUp) R.string.settings_account_have_account else R.string.settings_account_need_account))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (isSignUp) onSignUp(email, password, displayName) else onSignIn(email, password) },
                enabled = !busy && !googleBusy,
                shape = RoundedCornerShape(3.dp),
            ) {
                Text(stringResource(if (isSignUp) R.string.settings_account_create else R.string.settings_account_continue))
            }
        },
        dismissButton = {
            Column {
                TextButton(
                    onClick = { scope.launch {
                        googleBusy = true
                        try {
                            val (idToken, nonce) = requestGoogleIdToken()
                            onGoogleSignIn(idToken, nonce)
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            onAuthFailure()
                        } finally {
                            googleBusy = false
                        }
                    } },
                    enabled = !busy && !googleBusy,
                ) { Text(stringResource(R.string.settings_account_google)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_account_cancel)) }
            }
        },
    )
}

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
            Button(onClick = { onSave(name); onDismiss() }, enabled = !busy,
                shape = RoundedCornerShape(3.dp)) { Text(stringResource(R.string.settings_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) } },
    )
}

@Composable
private fun AccountTextField(value: String, onChange: (String) -> Unit, label: Int, password: Boolean = false) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        shape = RoundedCornerShape(3.dp),
    )
}
