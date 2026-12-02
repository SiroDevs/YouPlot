package com.you.plot.feature.settings.view.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.you.plot.feature.settings.R
import kotlinx.coroutines.launch

private const val EMAIL_CODE_LENGTH = 6

// Collects an email address and its emailed one-time code.
@Composable
internal fun AccountAccessDialog(
    busy: Boolean,
    showError: Boolean,
    codeEmail: String?,
    onDismiss: () -> Unit,
    onRequestEmailCode: (String) -> Unit,
    onVerifyEmailCode: (String, String) -> Unit,
    onGoogleSignIn: (String, String?) -> Unit,
    requestGoogleIdToken: suspend () -> Pair<String, String?>,
    onAuthFailure: () -> Unit,
    onChangeEmail: () -> Unit,
) {
    var email by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable(codeEmail) { mutableStateOf("") }
    var googleBusy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val activeEmail = codeEmail ?: email.trim()
    val isCodeStep = codeEmail != null
    val isLoading = busy || googleBusy
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_account_sign_in)) },
        text = {
            if (isLoading) AccountAccessLoadingSkeleton() else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isCodeStep) {
                    Text(stringResource(R.string.settings_account_code_sent, activeEmail))
                    AccountTextField(
                        value = code,
                        onChange = { enteredCode ->
                            code = enteredCode.filter(Char::isDigit).take(EMAIL_CODE_LENGTH)
                        },
                        label = R.string.settings_account_code,
                        keyboardType = KeyboardType.Number,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { code = ""; onRequestEmailCode(activeEmail) }) {
                            Text(stringResource(R.string.settings_account_resend_code))
                        }
                        TextButton(onClick = onChangeEmail) {
                            Text(stringResource(R.string.settings_account_change_email))
                        }
                    }
                } else {
                    Text(stringResource(R.string.settings_account_email_code_description))
                    AccountTextField(
                        value = email,
                        onChange = { email = it },
                        label = R.string.settings_account_email,
                        keyboardType = KeyboardType.Email,
                    )
                }
                if (showError) Text(stringResource(R.string.settings_account_error))
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isCodeStep) onVerifyEmailCode(activeEmail, code) else onRequestEmailCode(activeEmail)
                },
                enabled = !isLoading && if (isCodeStep) code.length == EMAIL_CODE_LENGTH else activeEmail.isNotBlank(),
                shape = RoundedCornerShape(3.dp),
            ) {
                Text(stringResource(if (isCodeStep) R.string.settings_account_verify_code else R.string.settings_account_send_code))
            }
        },
        dismissButton = {
            Column {
                TextButton(
                    onClick = {
                        scope.launch {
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
                        }
                    },
                    enabled = !isLoading,
                ) { Text(stringResource(R.string.settings_account_google)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_account_cancel)) }
            }
        },
    )
}

// Shows the shape of the account form while an auth request is in flight.
@Composable
private fun AccountAccessLoadingSkeleton() {
    val shimmer = rememberInfiniteTransition(label = "account-auth-skeleton")
        .animateFloat(
            initialValue = 0.25f,
            targetValue = 0.7f,
            animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
            label = "account-auth-skeleton-alpha",
        )
    val color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = shimmer.value)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth(0.65f).height(16.dp).background(color, RoundedCornerShape(3.dp)))
        Box(Modifier.fillMaxWidth().height(56.dp).background(color, RoundedCornerShape(3.dp)))
        Box(Modifier.fillMaxWidth(0.45f).height(36.dp).background(color, RoundedCornerShape(3.dp)))
    }
}
