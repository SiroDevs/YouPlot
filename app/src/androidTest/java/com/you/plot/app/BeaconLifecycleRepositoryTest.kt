package com.you.plot.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.you.plot.core.common.entity.SportType
import com.you.plot.core.database.AppDatabase
import com.you.plot.core.database.model.ActivityEntity
import com.you.plot.core.database.model.BeaconEntity
import com.you.plot.core.database.model.PlanEntity
import com.you.plot.core.database.model.RouteEntity
import com.you.plot.core.database.model.TrackPointEntity
import com.you.plot.core.data.impls.BeaconLifecycleRepoImpl
import com.you.plot.core.domain.entity.BeaconCreateRequest
import com.you.plot.core.domain.entity.BeaconCredentials
import com.you.plot.core.domain.entity.BeaconPublishStatus
import com.you.plot.core.domain.entity.BeaconShareLink
import com.you.plot.core.domain.entity.BeaconStats
import com.you.plot.core.domain.entity.BeaconUploadPoint
import com.you.plot.core.domain.repos.BeaconFlushScheduler
import com.you.plot.core.domain.repos.BeaconRemoteApi
import com.you.plot.core.domain.repos.BeaconTokenStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

// Verifies deleting a beacon revokes its link without deleting the activity route.
@RunWith(AndroidJUnit4::class)
class BeaconLifecycleRepositoryTest {
    @Test
    fun deleteRevokesLinkAndPreservesRecordedPoints() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        val activityId = insertActivity(database)
        val credentials = BeaconCredentials("remote", "abcdefghijklmnopqrstuv", "https://example.com/b/abcdefghijklmnopqrstuv", "publish-token", System.currentTimeMillis() + 60_000L)
        database.beaconDao().upsert(beaconEntity(activityId))
        database.trackPointDao().insert(pointEntity(activityId))
        val remoteApi = RecordingBeaconRemoteApi()
        val tokenStore = MemoryBeaconTokenStore(credentials)
        val repository = BeaconLifecycleRepoImpl(
            database,
            database.beaconDao(),
            remoteApi,
            tokenStore,
            object : BeaconFlushScheduler {
                override fun enqueue(activityId: Long, initialDelayMs: Long) = Unit
            },
        )

        assertTrue(runCatching { repository.delete(activityId) }.isFailure)
        repository.delete(activityId)

        assertEquals("publish-token", remoteApi.endedToken)
        assertEquals(1, remoteApi.endCalls)
        assertEquals(0, remoteApi.retentionHours)
        assertTrue(tokenStore.deleted)
        assertNull(database.beaconDao().getByActivityId(activityId))
        assertEquals(1, activityPointCount(database, activityId))
        assertEquals(0, database.trackPointDao().getPendingUploadCount(activityId))
        database.close()
    }

    // Inserts the foreign-key records needed for one activity test row.
    private suspend fun insertActivity(database: AppDatabase): Long {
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
        return database.activityDao().insertActivity(ActivityEntity(
            planId = planId, routeId = routeId, status = "IN_PROGRESS", startedAt = 1L,
            elapsedTime = 0L, currentLat = null, currentLng = null, currentSpeed = 0.0,
            distCovered = 0.0, waypointProgress = "[]", estimatedCompletion = null,
        ))
    }

    // Counts retained activity breadcrumbs after the beacon association is cleared.
    private fun activityPointCount(database: AppDatabase, activityId: Long): Int =
        database.openHelper.readableDatabase
            .query("SELECT COUNT(*) FROM track_points WHERE activityId = $activityId")
            .use { cursor -> cursor.moveToFirst(); cursor.getInt(0) }

    private fun beaconEntity(activityId: Long) = BeaconEntity(
        activityId = activityId, remoteId = "remote", status = "live", createdAtMillis = 1L,
        expiresAtMillis = System.currentTimeMillis() + 60_000L, updatedAtMillis = 1L,
        lastUploadedSequence = 0L, showSpeed = true, delaySeconds = 0, chatMode = "viewers",
    )

    private fun pointEntity(activityId: Long) = TrackPointEntity(
        activityId = activityId, sequence = 1L, beaconActivityId = activityId, beaconSequence = 1L,
        recordedAtMillis = 1L, latitude = 0.0, longitude = 0.0, accuracyMeters = null,
        speedMetersPerSecond = null, bearingDegrees = null, altitudeMeters = null, batteryPercent = null,
    )
}

// Records the server revocation request made by the repository.
private class RecordingBeaconRemoteApi : BeaconRemoteApi {
    var endedToken: String? = null
    var retentionHours: Int? = null
    var endCalls = 0
    override suspend fun create(request: BeaconCreateRequest) = error("Unexpected create")
    override suspend fun resetLink(token: String) = BeaconShareLink("abcdefghijklmnopqrstuv", "https://example.com/b/abcdefghijklmnopqrstuv")
    override suspend fun setState(token: String, status: BeaconPublishStatus, stats: BeaconStats?) = Unit
    override suspend fun end(token: String, retentionHours: Int): Long? {
        endCalls++
        endedToken = token
        this.retentionHours = retentionHours
        return null
    }
    override suspend fun uploadPoints(token: String, points: List<BeaconUploadPoint>) = points.size
}

// Keeps test credentials in memory and records local credential deletion.
private class MemoryBeaconTokenStore(private val credentials: BeaconCredentials) : BeaconTokenStore {
    var deleted = false
    private var failNextDelete = true
    override suspend fun save(activityId: Long, credentials: BeaconCredentials) = Unit
    override suspend fun get(activityId: Long) = credentials
    override suspend fun delete(activityId: Long) {
        if (failNextDelete) {
            failNextDelete = false
            error("Simulated encrypted-store failure")
        }
        deleted = true
    }
}
