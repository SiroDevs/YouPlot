package com.you.plot.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.you.plot.core.common.entity.SportType
import com.you.plot.core.data.impls.BeaconLifecycleRepoImpl
import com.you.plot.core.database.AppDatabase
import com.you.plot.core.database.model.ActivityEntity
import com.you.plot.core.database.model.BeaconEntity
import com.you.plot.core.database.model.PlanEntity
import com.you.plot.core.database.model.RouteEntity
import com.you.plot.core.database.model.TrackPointEntity
import com.you.plot.core.domain.entity.BeaconCreateRequest
import com.you.plot.core.domain.entity.BeaconCredentials
import com.you.plot.core.domain.entity.BeaconPublishStatus
import com.you.plot.core.domain.entity.BeaconShareLink
import com.you.plot.core.domain.entity.BeaconStats
import com.you.plot.core.domain.entity.BeaconUploadPoint
import com.you.plot.core.domain.entity.AccountProfile
import com.you.plot.core.domain.entity.AccountSession
import com.you.plot.core.domain.repos.AccountSessionStore
import com.you.plot.core.domain.repos.BeaconFlushScheduler
import com.you.plot.core.domain.repos.BeaconRemoteApi
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

// Verifies deleting a beacon revokes its link while retaining activity points.
@RunWith(AndroidJUnit4::class)
class BeaconLifecycleRepositoryTest {
    // Resumes one plan beacon after its previous activity was paused.
    @Test
    fun createResumesPausedPlanBeaconAndRecoversSequence() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        val (planId, activityId) = insertActivity(database)
        database.beaconDao().upsert(beaconEntity(planId).copy(status = "paused"))
        val remoteApi = RecordingBeaconRemoteApi().apply {
            credentials = BeaconCredentials(
                remoteId = "remote",
                slug = "abcdefghijklmnopqrstuv",
                shareUrl = "https://example.com/b/abcdefghijklmnopqrstuv",
                expiresAtMillis = System.currentTimeMillis() + 120_000L,
                existing = true,
                status = "live",
            )
            lastSequence = 7L
        }
        val accountStore = object : AccountSessionStore {
            override suspend fun get() = AccountSession(
                accessToken = "access",
                refreshToken = "refresh",
                expiresAtMillis = Long.MAX_VALUE,
                profile = AccountProfile("owner-id", "owner@example.com", "Owner"),
            )
            override suspend fun save(session: AccountSession) = Unit
            override suspend fun clear() = Unit
        }
        val repository = BeaconLifecycleRepoImpl(
            database,
            database.beaconDao(),
            remoteApi,
            accountStore,
            object : BeaconFlushScheduler {
                override fun enqueue(activityId: Long, initialDelayMs: Long) = Unit
            },
        )

        repository.create(activityId, BeaconCreateRequest(alias = "Owner"))

        val resumed = database.beaconDao().getByPlanId(planId)
        assertEquals("plan:$planId", remoteApi.createdClientRef)
        assertEquals(1, remoteApi.createCalls)
        assertEquals("live", resumed?.status)
        assertEquals(8L, resumed?.nextSequence)
        database.close()
    }

    // Keeps progress updates from reviving a beacon after the owner paused it.
    @Test
    fun statsUpdateDoesNotResumePausedBeacon() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        val (planId, activityId) = insertActivity(database)
        database.beaconDao().upsert(beaconEntity(planId).copy(status = "paused"))
        val remoteApi = RecordingBeaconRemoteApi()
        val repository = BeaconLifecycleRepoImpl(
            database,
            database.beaconDao(),
            remoteApi,
            EmptyAccountSessionStore,
            object : BeaconFlushScheduler {
                override fun enqueue(activityId: Long, initialDelayMs: Long) = Unit
            },
        )

        repository.updateStats(activityId, BeaconStats(distanceKm = 1.0, elapsedSeconds = 60L))

        assertEquals(0, remoteApi.statsUpdateCalls)
        assertEquals("paused", database.beaconDao().getByPlanId(planId)?.status)
        database.close()
    }

    @Test
    fun deleteRevokesLinkAndPreservesRecordedPoints() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        val (planId, activityId) = insertActivity(database)
        database.beaconDao().upsert(beaconEntity(planId))
        database.trackPointDao().insert(pointEntity(activityId, planId))
        val remoteApi = RecordingBeaconRemoteApi()
        val repository = BeaconLifecycleRepoImpl(
            database,
            database.beaconDao(),
            remoteApi,
            EmptyAccountSessionStore,
            object : BeaconFlushScheduler {
                override fun enqueue(activityId: Long, initialDelayMs: Long) = Unit
            },
        )

        repository.delete(activityId)

        assertEquals("remote", remoteApi.endedBeaconId)
        assertEquals(1, remoteApi.endCalls)
        assertEquals(0, remoteApi.retentionHours)
        assertNull(database.beaconDao().getByActivityId(activityId))
        assertEquals(1, activityPointCount(database, activityId))
        assertEquals(0, database.trackPointDao().getPendingUploadCount(planId))
        database.close()
    }

    // Inserts route, plan, and activity rows for the repository test.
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

    // Counts retained activity breadcrumbs after the beacon association is cleared.
    private fun activityPointCount(database: AppDatabase, activityId: Long): Int =
        database.openHelper.readableDatabase
            .query("SELECT COUNT(*) FROM track_points WHERE activityId = $activityId")
            .use { cursor -> cursor.moveToFirst(); cursor.getInt(0) }

    private fun beaconEntity(planId: Long) = BeaconEntity(
        planId = planId, clientRef = "plan:$planId", ownerUserId = "owner-id",
        remoteId = "remote", slug = "abcdefghijklmnopqrstuv",
        shareUrl = "https://example.com/b/abcdefghijklmnopqrstuv", status = "live",
        createdAtMillis = 1L, expiresAtMillis = System.currentTimeMillis() + 60_000L,
        updatedAtMillis = 1L, lastUploadedSequence = 0L, nextSequence = 1L, showSpeed = true,
        delaySeconds = 0, chatMode = "members",
    )

    private fun pointEntity(activityId: Long, planId: Long) = TrackPointEntity(
        activityId = activityId, sequence = 1L, beaconPlanId = planId, beaconSequence = 1L,
        recordedAtMillis = 1L, latitude = 0.0, longitude = 0.0, accuracyMeters = null,
        speedMetersPerSecond = null, bearingDegrees = null, altitudeMeters = null, batteryPercent = null,
    )
}

private object EmptyAccountSessionStore : AccountSessionStore {
    override suspend fun get(): AccountSession? = null
    override suspend fun save(session: AccountSession) = Unit
    override suspend fun clear() = Unit
}

// Records owner-session deletion calls made by the lifecycle repository.
private class RecordingBeaconRemoteApi : BeaconRemoteApi {
    var credentials: BeaconCredentials? = null
    var createdClientRef: String? = null
    var createCalls = 0
    var lastSequence = 0L
    var statsUpdateCalls = 0
    var galleryVisibility: Boolean? = null
    var endedBeaconId: String? = null
    var retentionHours: Int? = null
    var endCalls = 0

    override suspend fun create(clientRef: String, request: BeaconCreateRequest): BeaconCredentials {
        createCalls++
        createdClientRef = clientRef
        return requireNotNull(credentials)
    }
    override suspend fun getLastSequence(beaconId: String) = lastSequence
    override suspend fun resetLink(beaconId: String) = BeaconShareLink("slug", "https://example.com/b/slug")
    override suspend fun setState(beaconId: String, status: BeaconPublishStatus, stats: BeaconStats?) = Unit
    // Captures the owner-selected gallery visibility.
    override suspend fun setGalleryVisibility(beaconId: String, enabled: Boolean) { galleryVisibility = enabled }
    override suspend fun updateStats(beaconId: String, stats: BeaconStats) { statsUpdateCalls++ }
    override suspend fun end(beaconId: String, retentionHours: Int): Long? {
        endCalls++
        endedBeaconId = beaconId
        this.retentionHours = retentionHours
        return null
    }
    override suspend fun uploadPoints(beaconId: String, points: List<BeaconUploadPoint>) = points.size
}
