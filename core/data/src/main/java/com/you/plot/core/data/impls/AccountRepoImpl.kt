package com.you.plot.core.data.impls

import android.net.Uri
import androidx.room.withTransaction
import com.you.plot.core.database.AppDatabase
import com.you.plot.core.data.network.SupabaseAuthException
import com.you.plot.core.domain.entity.AccountProfile
import com.you.plot.core.domain.entity.AccountSession
import com.you.plot.core.domain.entity.AccountSignUpResult
import com.you.plot.core.domain.repos.AccountRemoteApi
import com.you.plot.core.domain.repos.AccountRepo
import com.you.plot.core.domain.repos.AccountSessionProvider
import com.you.plot.core.domain.repos.AccountSessionStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

// Owns signed-in account flows and refreshes encrypted Supabase sessions.
@Singleton
class AccountRepoImpl @Inject constructor(
    private val remoteApi: AccountRemoteApi,
    private val sessionStore: AccountSessionStore,
    private val database: AppDatabase,
) : AccountRepo, AccountSessionProvider {
    private val account = MutableStateFlow<AccountProfile?>(null)
    private val refreshMutex = Mutex()

    override fun observeAccount(): Flow<AccountProfile?> = account.asStateFlow()

    override suspend fun loadAccount() {
        val session = sessionStore.get()
        if (session == null) {
            account.value = null
            return
        }
        account.value = try {
            if (session.expiresAtMillis <= System.currentTimeMillis() + REFRESH_WINDOW_MILLIS) {
                refresh(session).profile
            } else session.profile
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            session.profile
        }
    }

    override suspend fun signUp(email: String, password: String, displayName: String): AccountSignUpResult {
        require(email.isValidEmail()) { "Enter a valid email address." }
        require(password.length >= MIN_PASSWORD_LENGTH) { "Password must be at least 8 characters." }
        require(displayName.trim().length in 2..MAX_DISPLAY_NAME_LENGTH) { "Name must be 2 to 32 characters." }
        val session = remoteApi.signUp(email.trim(), password, displayName.trim())
        if (session != null) saveSession(session)
        return AccountSignUpResult(session == null, session?.profile)
    }

    override suspend fun signIn(email: String, password: String): AccountProfile {
        val session = remoteApi.signIn(email.trim(), password)
        saveSession(session)
        return session.profile
    }

    override suspend fun signInWithGoogle(idToken: String, nonce: String?): AccountProfile {
        val session = remoteApi.signInWithGoogle(idToken, nonce)
        saveSession(session)
        return session.profile
    }

    override suspend fun setDisplayName(displayName: String) {
        val cleanName = displayName.trim()
        require(cleanName.length in 2..MAX_DISPLAY_NAME_LENGTH) { "Name must be 2 to 32 characters." }
        remoteApi.setDisplayName(requireAccessToken(), cleanName)
        val session = requireNotNull(sessionStore.get())
        val updated = session.copy(profile = session.profile.copy(displayName = cleanName))
        sessionStore.save(updated)
        account.value = updated.profile
    }

    override suspend fun completeAuthCallback(uri: String) {
        val callback = Uri.parse(uri)
        require(callback.scheme == AUTH_SCHEME && callback.host == AUTH_HOST)
        val query = Uri.parse("https://callback.local/?${callback.encodedFragment.orEmpty()}")
        val accessToken = callback.getQueryParameter("access_token") ?: query.getQueryParameter("access_token")
            ?: error("The sign-in link is missing its access token.")
        val refreshToken = callback.getQueryParameter("refresh_token") ?: query.getQueryParameter("refresh_token")
            ?: error("The sign-in link is missing its refresh token.")
        val expiresIn = (callback.getQueryParameter("expires_in") ?: query.getQueryParameter("expires_in"))
            ?.toLongOrNull() ?: DEFAULT_SESSION_SECONDS
        val profile = remoteApi.getProfile(accessToken)
        saveSession(AccountSession(accessToken, refreshToken, System.currentTimeMillis() + expiresIn * 1000L, profile))
    }

    override suspend fun signOut() {
        clearLocalAccountState()
    }

    override suspend fun deleteAccount() {
        remoteApi.deleteAccount(requireAccessToken())
        clearLocalAccountState()
    }

    override suspend fun requireAccessToken(forceRefresh: Boolean): String = refreshMutex.withLock {
        val session = requireNotNull(sessionStore.get()) { "Sign in to your YouPlot account first." }
        if (forceRefresh || session.expiresAtMillis <= System.currentTimeMillis() + REFRESH_WINDOW_MILLIS) {
            refresh(session).accessToken
        } else session.accessToken
    }

    private suspend fun refresh(session: AccountSession): AccountSession {
        return try {
            val refreshed = remoteApi.refresh(session)
            saveSession(refreshed)
            refreshed
        } catch (exception: Exception) {
            if (exception is CancellationException) throw exception
            if (exception is SupabaseAuthException && exception.statusCode in INVALID_SESSION_STATUSES) {
                clearLocalAccountState()
            }
            throw exception
        }
    }

    private suspend fun saveSession(session: AccountSession) {
        val previous = sessionStore.get()
        if (previous?.profile?.userId != session.profile.userId) clearLocalBeaconData()
        sessionStore.save(session)
        account.value = session.profile
    }

    private suspend fun clearLocalAccountState() = withContext(NonCancellable) {
        try {
            sessionStore.clear()
        } finally {
            try {
                clearLocalBeaconData()
            } finally {
                account.value = null
            }
        }
    }

    private suspend fun clearLocalBeaconData() {
        database.withTransaction {
            database.beaconDao().deleteAll()
            database.trackPointDao().clearAllBeaconAssociations()
        }
    }
}

private fun String.isValidEmail() = EMAIL_PATTERN.matches(trim())

private const val MIN_PASSWORD_LENGTH = 8
private const val MAX_DISPLAY_NAME_LENGTH = 32
private const val REFRESH_WINDOW_MILLIS = 60_000L
private const val DEFAULT_SESSION_SECONDS = 3600L
private const val AUTH_SCHEME = "youplot"
private const val AUTH_HOST = "auth"
private val INVALID_SESSION_STATUSES = setOf(400, 401)
private val EMAIL_PATTERN = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
