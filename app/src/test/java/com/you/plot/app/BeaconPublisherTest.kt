package com.you.plot.app

import com.you.plot.core.common.entity.GeoFix
import com.you.plot.core.data.network.BeaconApiException
import com.you.plot.core.database.daos.BeaconDao
import com.you.plot.core.database.model.BeaconDashboardRow
import com.you.plot.core.database.model.BeaconEntity
import com.you.plot.core.domain.repos.BeaconFlushResult
import com.you.plot.core.domain.repos.BeaconUploadRepo
import com.you.plot.core.domain.usecase.tracker.FlushBeaconPointsUseCase
import com.you.plot.core.domain.entity.ActivityActivity
import com.you.plot.feature.tracker.service.BeaconPublisher
import com.you.plot.feature.tracker.service.BeaconStatsPublisher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

// Verifies that active uploads follow current movement cadence changes.
class BeaconPublisherTest {
    // Restarts a pending flush timer when movement changes the upload interval.
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun cadenceChangeRestartsPendingFlushTimer() = runTest {
        val uploadRepo = RecordingBeaconUploadRepo()
        val publisher = BeaconPublisher(
            LiveBeaconDao(),
            FlushBeaconPointsUseCase(uploadRepo),
            NO_OP_STATS_PUBLISHER,
        )
        publisher.start(backgroundScope, ACTIVITY_ID)
        runCurrent()

        publisher.onFix(fix(speedMetersPerSecond = 0.1f), activity())
        runCurrent()
        advanceTimeBy(5_000L)
        publisher.onFix(fix(speedMetersPerSecond = 1f), activity())
        runCurrent()
        advanceTimeBy(9_999L)
        runCurrent()
        assertEquals(0, uploadRepo.flushCount)

        advanceTimeBy(1L)
        runCurrent()
        assertEquals(1, uploadRepo.flushCount)
        publisher.stop()
    }

    // Waits for the server's Retry-After window before repeating a rate-limited upload.
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun publisherHonorsRetryAfterMinimum() = runTest {
        val uploadRepo = RecordingBeaconUploadRepo(BeaconApiException(
            statusCode = 429,
            errorCode = "rate_limited",
            retryAfterMillis = 30_000L,
        ))
        val publisher = BeaconPublisher(
            LiveBeaconDao(),
            FlushBeaconPointsUseCase(uploadRepo),
            NO_OP_STATS_PUBLISHER,
        )
        publisher.start(backgroundScope, ACTIVITY_ID)
        runCurrent()

        advanceTimeBy(10_000L)
        runCurrent()
        assertEquals(1, uploadRepo.flushCount)
        advanceTimeBy(39_999L)
        runCurrent()
        assertEquals(1, uploadRepo.flushCount)
        advanceTimeBy(1L)
        runCurrent()
        assertEquals(2, uploadRepo.flushCount)
        publisher.stop()
    }

    // Creates a minimal location fix for movement cadence checks.
    private fun fix(speedMetersPerSecond: Float) = GeoFix(
        latitude = 0.0,
        longitude = 0.0,
        accuracyMeters = 5f,
        speedMetersPerSecond = speedMetersPerSecond,
        bearingDegrees = null,
        altitudeMeters = null,
        recordedAtMillis = 1_000L,
    )

    // Creates an activity that should not publish stats during cadence tests.
    private fun activity() = ActivityActivity(planId = ACTIVITY_ID, routeId = 1L)

    // Records foreground flushes without network or database work.
    private class RecordingBeaconUploadRepo(private val failure: Exception? = null) : BeaconUploadRepo {
        var flushCount = 0

        // Counts flush requests made by the foreground publisher.
        override suspend fun flush(activityId: Long): BeaconFlushResult {
            flushCount += 1
            failure?.let { throw it }
            return BeaconFlushResult.Drained
        }
    }

    // Supplies a live beacon row and no-op persistence for publisher tests.
    private class LiveBeaconDao : BeaconDao {
        // Keeps unused dashboard observation empty in this test fake.
        override fun observeDashboardRows(): Flow<List<BeaconDashboardRow>> = flowOf(emptyList())

        // Provides a live row for the publisher's lifecycle observation.
        override fun observeByActivityId(activityId: Long): Flow<BeaconEntity?> = flowOf(
            BeaconEntity(
                planId = activityId,
                clientRef = "plan:$activityId",
                ownerUserId = "owner-id",
                remoteId = "remote-id",
                slug = "test-slug",
                shareUrl = "https://example.test/b/test-slug",
                status = LIVE_STATUS,
                createdAtMillis = 0L,
                expiresAtMillis = 0L,
                updatedAtMillis = 0L,
                lastUploadedSequence = 0L,
                nextSequence = 1L,
                showSpeed = true,
                delaySeconds = 0,
                chatMode = "members",
            ),
        )

        // Keeps unused DAO reads empty in this test fake.
        override suspend fun getByActivityId(activityId: Long): BeaconEntity? = null

        override suspend fun getByPlanId(planId: Long): BeaconEntity? = null

        override suspend fun getPlanIdForActivity(activityId: Long): Long? = null

        // Keeps unused DAO inserts inert in this test fake.
        override suspend fun upsert(beacon: BeaconEntity) = Unit

        // Keeps unused upload acknowledgements inert in this test fake.
        override suspend fun markUploaded(planId: Long, sequence: Long, updatedAtMillis: Long) = Unit

        // Keeps unused end-state updates inert in this test fake.
        override suspend fun markEnded(planId: Long, updatedAtMillis: Long) = Unit

        // Keeps unused entity updates inert in this test fake.
        override suspend fun update(beacon: BeaconEntity) = Unit

        // Keeps unused deletes inert in this test fake.
        override suspend fun deleteForPlan(planId: Long) = Unit

        override suspend fun deleteAll() = Unit

        override suspend fun getNextSequence(planId: Long): Long? = null

        override suspend fun advanceSequence(planId: Long, sequence: Long) = Unit

        override suspend fun recoverSequence(planId: Long, sequence: Long) = Unit
    }
}

private val NO_OP_STATS_PUBLISHER = BeaconStatsPublisher { }

private const val ACTIVITY_ID = 7L
private const val LIVE_STATUS = "live"
