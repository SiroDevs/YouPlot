package com.you.plot.core.data.impls

import androidx.room.withTransaction
import com.you.plot.core.database.AppDatabase
import com.you.plot.core.data.network.YouPlotAuthException
import com.you.plot.core.domain.entity.AccountProfile
import com.you.plot.core.domain.entity.AccountSession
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

// Owns signed-in account flows and refreshes encrypted YouPlot sessions.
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

    override suspend fun requestSignInCode(email: String) {
        require(email.isValidEmail()) { "Enter a valid email address." }
        remoteApi.requestSignInCode(email.trim())
    }

    override suspend fun verifySignInCode(email: String, code: String): AccountProfile {
        require(email.isValidEmail()) { "Enter a valid email address." }
        require(EMAIL_CODE_PATTERN.matches(code.trim())) { "Enter the six-digit email code." }
        val session = remoteApi.verifySignInCode(email.trim(), code.trim())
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

    override suspend fun signOut() {
        val refreshToken = sessionStore.get()?.refreshToken
        clearLocalAccountState()
        if (refreshToken != null) revokeRemoteSession(refreshToken)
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
            if (exception is YouPlotAuthException && exception.statusCode in INVALID_SESSION_STATUSES) {
                clearLocalAccountState()
            }
            throw exception
        }
    }

    // Revokes the server session after local sign-out, ignoring network failures.
    private suspend fun revokeRemoteSession(refreshToken: String) {
        try {
            remoteApi.logout(refreshToken)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return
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

private const val MAX_DISPLAY_NAME_LENGTH = 32
private const val REFRESH_WINDOW_MILLIS = 60_000L
private val INVALID_SESSION_STATUSES = setOf(400, 401)
private val EMAIL_PATTERN = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
private val EMAIL_CODE_PATTERN = Regex("^\\d{6}$")
