package com.you.plot.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.you.plot.core.common.entity.SportType
import com.you.plot.core.data.impls.AccountRepoImpl
import com.you.plot.core.database.AppDatabase
import com.you.plot.core.database.model.ActivityEntity
import com.you.plot.core.database.model.BeaconEntity
import com.you.plot.core.database.model.PlanEntity
import com.you.plot.core.database.model.RouteEntity
import com.you.plot.core.database.model.TrackPointEntity
import com.you.plot.core.domain.entity.AccountProfile
import com.you.plot.core.domain.entity.AccountSession
import com.you.plot.core.domain.repos.AccountRemoteApi
import com.you.plot.core.domain.repos.AccountSessionStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

// Verifies account deletion clears owner state but preserves recorded activity points.
@RunWith(AndroidJUnit4::class)
class AccountDeletionRepositoryTest {
    @Test
    fun deleteAccountClearsOwnerSessionAndBeaconAssociations() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        val (planId, activityId) = insertActivity(database)
        database.beaconDao().upsert(beaconEntity(planId))
        database.trackPointDao().insert(pointEntity(activityId, planId))
        val sessionStore = RecordingSessionStore()
        val remoteApi = RecordingAccountRemoteApi()
        val repository = AccountRepoImpl(remoteApi, sessionStore, database)

        repository.loadAccount()
        repository.deleteAccount()

        assertEquals("access-token", remoteApi.deletedAccessToken)
        assertNull(sessionStore.session)
        assertNull(repository.observeAccount().first())
        assertNull(database.beaconDao().getByPlanId(planId))
        assertEquals(0, pointCount(database, "SELECT COUNT(*) FROM track_points WHERE beaconPlanId IS NOT NULL"))
        assertEquals(1, pointCount(database, "SELECT COUNT(*) FROM track_points"))
        database.close()
    }

    @Test
    fun signOutRevokesServerSessionAndClearsLocalState() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        val sessionStore = RecordingSessionStore()
        val remoteApi = RecordingAccountRemoteApi()
        val repository = AccountRepoImpl(remoteApi, sessionStore, database)

        repository.loadAccount()
        repository.signOut()

        assertEquals("refresh-token", remoteApi.loggedOutRefreshToken)
        assertNull(sessionStore.session)
        assertNull(repository.observeAccount().first())
        database.close()
    }

    private suspend fun insertActivity(database: AppDatabase): Pair<Long, Long> {
        val routeId = database.routeDao().insertRoute(RouteEntity(
            name = "Test route", description = "", sportType = SportType.RUNNING,
            startLat = 0.0, startLng = 0.0, endLat = 0.0, endLng = 0.0,
            waypoints = "[]", elevationPoints = "[]", totalDist = 0.0,
            elevationGain = 0.0, elevationLoss = 0.0, isRoundTrip = false, createdAt = 1L,
        ))
        val planId = database.planDao().insertPlan(PlanEntity(
            routeId = routeId, name = "Test plan", description = "", startDate = 1L,
            numberOfDays = 1, avgSpeed = 0.0, avgDailyDist = 0.0, createdAt = 1L,
        ))
        val activityId = database.activityDao().insertActivity(ActivityEntity(
            planId = planId, routeId = routeId, status = "IN_PROGRESS", startedAt = 1L,
            elapsedTime = 0L, currentLat = null, currentLng = null, currentSpeed = 0.0,
            distCovered = 0.0, waypointProgress = "[]", estimatedCompletion = null,
        ))
        return planId to activityId
    }

    private fun beaconEntity(planId: Long) = BeaconEntity(
        planId = planId, clientRef = "plan:$planId", ownerUserId = "owner-id",
        remoteId = "remote", slug = "abcdefghijklmnopqrstuv", shareUrl = "https://example.com/b/abcdefghijklmnopqrstuv",
        status = "live", createdAtMillis = 1L, expiresAtMillis = Long.MAX_VALUE, updatedAtMillis = 1L,
        lastUploadedSequence = 0L, nextSequence = 1L, showSpeed = true, delaySeconds = 0, chatMode = "members",
    )

    private fun pointEntity(activityId: Long, planId: Long) = TrackPointEntity(
        activityId = activityId, sequence = 1L, beaconPlanId = planId, beaconSequence = 1L,
        recordedAtMillis = 1L, latitude = 0.0, longitude = 0.0, accuracyMeters = null,
        speedMetersPerSecond = null, bearingDegrees = null, altitudeMeters = null, batteryPercent = null,
    )

    private fun pointCount(database: AppDatabase, query: String): Int =
        database.openHelper.readableDatabase.query(query)
            .use { cursor -> cursor.moveToFirst(); cursor.getInt(0) }
}

private class RecordingSessionStore : AccountSessionStore {
    var session: AccountSession? = AccountSession(
        "access-token", "refresh-token", Long.MAX_VALUE,
        AccountProfile("owner-id", "owner@example.com", "Owner"),
    )

    override suspend fun get() = session
    override suspend fun save(session: AccountSession) { this.session = session }
    override suspend fun clear() { session = null }
}

private class RecordingAccountRemoteApi : AccountRemoteApi {
    var deletedAccessToken: String? = null
    var loggedOutRefreshToken: String? = null
    private val profile = AccountProfile("owner-id", "owner@example.com", "Owner")
    private val session = AccountSession("access-token", "refresh-token", Long.MAX_VALUE, profile)

    override suspend fun requestSignInCode(email: String) = Unit
    override suspend fun verifySignInCode(email: String, code: String) = session
    override suspend fun refresh(session: AccountSession) = this.session
    override suspend fun getProfile(accessToken: String) = profile
    override suspend fun setDisplayName(accessToken: String, displayName: String) = Unit
    override suspend fun deleteAccount(accessToken: String) { deletedAccessToken = accessToken }
    override suspend fun logout(refreshToken: String) { loggedOutRefreshToken = refreshToken }
}
