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
import com.you.plot.core.domain.entity.AccountSession
import com.you.plot.core.domain.entity.BeaconCreateRequest
import com.you.plot.core.domain.entity.BeaconCredentials
import com.you.plot.core.domain.entity.BeaconPublishStatus
import com.you.plot.core.domain.entity.BeaconShareLink
import com.you.plot.core.domain.entity.BeaconStats
import com.you.plot.core.domain.entity.BeaconUploadPoint
import com.you.plot.core.domain.repos.AccountSessionStore
import com.you.plot.core.domain.repos.BeaconFlushScheduler
import com.you.plot.core.domain.repos.BeaconRemoteApi
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

// Verifies gallery visibility reaches the API before updating Room state.
@RunWith(AndroidJUnit4::class)
class BeaconGalleryVisibilityRepositoryTest {
    // Changes visibility remotely before saving the new local setting.
    @Test
    fun persistsGalleryVisibilityAfterRemoteUpdate() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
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
        database.beaconDao().upsert(BeaconEntity(
            planId = planId, clientRef = "plan:$planId", ownerUserId = "owner-id",
            remoteId = "remote", slug = "abcdefghijklmnopqrstuv",
            shareUrl = "https://example.com/b/abcdefghijklmnopqrstuv", status = "live",
            createdAtMillis = 1L, expiresAtMillis = Long.MAX_VALUE, updatedAtMillis = 1L,
            lastUploadedSequence = 0L, nextSequence = 1L, showSpeed = true,
            delaySeconds = 0, chatMode = "members",
        ))
        val remoteApi = VisibilityRemoteApi()
        val repository = BeaconLifecycleRepoImpl(
            database, database.beaconDao(), remoteApi, EmptySessionStore,
            object : BeaconFlushScheduler {
                override fun enqueue(activityId: Long, initialDelayMs: Long) = Unit
            },
        )

        repository.setGalleryVisibility(activityId, false)

        assertEquals(false, remoteApi.enabled)
        assertFalse(database.beaconDao().getByActivityId(activityId)?.galleryEnabled ?: true)
        database.close()
    }
}

// Supplies no account because this repository operation uses its persisted owner beacon.
private object EmptySessionStore : AccountSessionStore {
    override suspend fun get(): AccountSession? = null
    override suspend fun save(session: AccountSession) = Unit
    override suspend fun clear() = Unit
}

// Captures only the gallery visibility update under test.
private class VisibilityRemoteApi : BeaconRemoteApi {
    var enabled: Boolean? = null
    override suspend fun create(clientRef: String, request: BeaconCreateRequest) = error("Unexpected create")
    override suspend fun getLastSequence(beaconId: String) = 0L
    override suspend fun resetLink(beaconId: String) = BeaconShareLink("slug", "https://example.com/b/slug")
    override suspend fun setState(beaconId: String, status: BeaconPublishStatus, stats: BeaconStats?) = Unit
    override suspend fun setGalleryVisibility(beaconId: String, enabled: Boolean) { this.enabled = enabled }
    override suspend fun updateStats(beaconId: String, stats: BeaconStats) = Unit
    override suspend fun end(beaconId: String, retentionHours: Int): Long? = null
    override suspend fun uploadPoints(beaconId: String, points: List<BeaconUploadPoint>) = points.size
}
