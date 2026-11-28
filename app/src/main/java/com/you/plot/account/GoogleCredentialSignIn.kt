package com.you.plot.account

import android.app.Activity
import android.util.Base64
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import java.security.MessageDigest
import java.security.SecureRandom

// Requests a Google ID token with a one-time nonce for Supabase Auth.
suspend fun requestGoogleIdToken(activity: Activity, serverClientId: String): Pair<String, String> {
    require(serverClientId.isNotBlank()) { "Google sign-in is not configured." }
    val nonce = ByteArray(NONCE_SIZE).also(SecureRandom()::nextBytes).encodeUrlSafe()
    val hashedNonce = MessageDigest.getInstance(SHA_256).digest(nonce.toByteArray()).encodeUrlSafe()
    val option = GetGoogleIdOption.Builder()
        .setServerClientId(serverClientId)
        .setFilterByAuthorizedAccounts(false)
        .setNonce(hashedNonce)
        .build()
    val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
    val result = CredentialManager.create(activity).getCredential(activity, request)
    val credential = result.credential as? CustomCredential
        ?: error("Google sign-in returned an unsupported credential.")
    require(credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
    return GoogleIdTokenCredential.createFrom(credential.data).idToken to nonce
}

private fun ByteArray.encodeUrlSafe() = Base64.encodeToString(
    this,
    Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
)

private const val NONCE_SIZE = 32
private const val SHA_256 = "SHA-256"
