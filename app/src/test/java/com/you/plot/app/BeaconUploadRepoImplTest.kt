package com.you.plot.app

import com.you.plot.core.data.impls.BeaconUploadRepoImpl
import com.you.plot.core.data.network.BeaconApiException
import com.you.plot.core.domain.repos.BeaconFlushResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

// Covers delayed point eligibility, bounded upload batches, and retryable failures.
class BeaconUploadRepoImplTest {
    // Drains 51 eligible points in batches capped at 50 and acknowledges each batch.
    @Test
    fun flushDrainsPendingPointsInBoundedBatches() = runBlocking {
        val trackPoints = FakeTrackPointDao((1L..51L).map { testTrackPoint(it, 1L) }.toMutableList())
        val remoteApi = RecordingBeaconRemoteApi()
        val beaconDao = FakeBeaconDao(testLiveBeacon(showSpeed = false))
        val repo = BeaconUploadRepoImpl(
            beaconDao,
            trackPoints,
            remoteApi,
        )

        assertEquals(BeaconFlushResult.Drained, repo.flush(TEST_ACTIVITY_ID))
        assertEquals(listOf(50, 1), remoteApi.batches.map { it.size })
        assertEquals((1L..51L).toList(), remoteApi.batches.flatten().map { it.sequence })
        assertEquals(51L, beaconDao.beacon?.lastUploadedSequence)
        assertEquals(0, trackPoints.getPendingUploadCount(TEST_PLAN_ID))
        assertNull(remoteApi.batches.flatten().first().speedMetersPerSecond)
    }

    // Keeps points local until the configured privacy delay expires.
    @Test
    fun flushWaitsWhenPrivacyDelayHoldsPendingPoints() = runBlocking {
        val trackPoints = FakeTrackPointDao(mutableListOf(testTrackPoint(1L, System.currentTimeMillis())))
        val remoteApi = RecordingBeaconRemoteApi()
        val repo = BeaconUploadRepoImpl(
            FakeBeaconDao(testLiveBeacon(delaySeconds = 60)),
            trackPoints,
            remoteApi,
        )

        val result = repo.flush(TEST_ACTIVITY_ID)
        assertTrue(result is BeaconFlushResult.WaitingForDelay)
        assertTrue((result as BeaconFlushResult.WaitingForDelay).delayMillis in 1L..60_000L)
        assertEquals(0, remoteApi.batches.size)
        assertEquals(1, trackPoints.getPendingUploadCount(TEST_PLAN_ID))
    }

    // Leaves a batch unacknowledged when the server requests a retry.
    @Test
    fun flushPropagatesRateLimitWithoutAcknowledgingPoints() = runBlocking {
        val trackPoints = FakeTrackPointDao(mutableListOf(testTrackPoint(1L, 1L)))
        val remoteApi = RecordingBeaconRemoteApi().apply {
            failure = BeaconApiException(429, "rate-limited")
        }
        val repo = BeaconUploadRepoImpl(
            FakeBeaconDao(testLiveBeacon()),
            trackPoints,
            remoteApi,
        )

        val thrown = runCatching { repo.flush(TEST_ACTIVITY_ID) }.exceptionOrNull()

        assertSame(remoteApi.failure, thrown)
        assertEquals(1, trackPoints.getPendingUploadCount(TEST_PLAN_ID))
        assertNull(trackPoints.points.single().uploadedAtMillis)
    }

    // Drops a permanently rejected client batch so the publisher cannot retry it forever.
    @Test
    fun flushAcknowledgesRejectedClientBatch() = runBlocking {
        val trackPoints = FakeTrackPointDao(mutableListOf(testTrackPoint(1L, 1L)))
        val remoteApi = RecordingBeaconRemoteApi().apply {
            failure = BeaconApiException(400, "invalid_points")
        }
        val beaconDao = FakeBeaconDao(testLiveBeacon())
        val repo = BeaconUploadRepoImpl(beaconDao, trackPoints, remoteApi)

        assertEquals(BeaconFlushResult.Drained, repo.flush(TEST_ACTIVITY_ID))
        assertEquals(0, trackPoints.getPendingUploadCount(TEST_PLAN_ID))
        assertEquals(1L, beaconDao.beacon?.lastUploadedSequence)
    }
}
