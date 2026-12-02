package com.you.plot.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.you.plot.core.common.entity.GeoFix
import com.you.plot.core.common.entity.SportType
import com.you.plot.core.data.impls.TrackPointRepoImpl
import com.you.plot.core.database.AppDatabase
import com.you.plot.core.database.model.ActivityEntity
import com.you.plot.core.database.model.BeaconEntity
import com.you.plot.core.database.model.PlanEntity
import com.you.plot.core.database.model.RouteEntity
import com.you.plot.core.database.model.StartPointEntity
import com.you.plot.core.domain.repos.BeaconFlushScheduler
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

// Verifies private fixes stay local and never enter the beacon upload batch.
@RunWith(AndroidJUnit4::class)
class BeaconPrivacyRepositoryTest {
    @Test
    fun privateFixIsStoredWithoutBeaconSequenceAndExcludedFromUpload() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        val (planId, activityId) = insertActivity(database)
        database.startPointDao().insert(StartPointEntity(
            name = "Home", latitude = 0.0, longitude = 0.0, isPrivate = true, privacyRadiusM = 500,
        ))
        database.beaconDao().upsert(beaconEntity(planId))
        val repository = TrackPointRepoImpl(database, database.startPointDao(), NoopFlushScheduler())

        repository.record(activityId, fix(latitude = 0.004, recordedAt = 1_000L))
        repository.record(activityId, fix(latitude = 0.006, recordedAt = 2_000L))

        val batch = database.trackPointDao().getUploadBatch(planId, Long.MAX_VALUE, 10)
        val privatePointCount = database.openHelper.readableDatabase.query(
            "SELECT COUNT(*) FROM track_points WHERE hidden = 1 AND beaconSequence IS NULL AND beaconPlanId IS NULL",
        ).use { cursor -> cursor.moveToFirst(); cursor.getInt(0) }
        assertEquals(1, privatePointCount)
        assertEquals(listOf(1L), batch.map { it.beaconSequence })
        assertEquals(2L, database.beaconDao().getNextSequence(planId))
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
        remoteId = "remote", slug = "abcdefghijklmnopqrstuv",
        shareUrl = "https://example.com/b/abcdefghijklmnopqrstuv", status = "live",
        createdAtMillis = 1L, expiresAtMillis = Long.MAX_VALUE, updatedAtMillis = 1L,
        lastUploadedSequence = 0L, nextSequence = 1L, showSpeed = true,
        delaySeconds = 0, chatMode = "members",
    )

    private fun fix(latitude: Double, recordedAt: Long) = GeoFix(
        latitude, 0.0, 5f, 1f, 0f, null, recordedAt, 90,
    )
}

private class NoopFlushScheduler : BeaconFlushScheduler {
    override fun enqueue(activityId: Long, initialDelayMs: Long) = Unit
}
