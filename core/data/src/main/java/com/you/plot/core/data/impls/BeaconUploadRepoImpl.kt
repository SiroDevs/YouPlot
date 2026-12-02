package com.you.plot.core.data.impls

import com.you.plot.core.data.network.BeaconApiException
import com.you.plot.core.database.daos.BeaconDao
import com.you.plot.core.database.daos.TrackPointDao
import com.you.plot.core.domain.entity.BeaconUploadPoint
import com.you.plot.core.domain.repos.BeaconFlushResult
import com.you.plot.core.domain.repos.BeaconRemoteApi
import com.you.plot.core.domain.repos.BeaconUploadRepo
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

// Drains eligible plan points using the broadcaster's refreshed account session.
@Singleton
class BeaconUploadRepoImpl @Inject constructor(
    private val beaconDao: BeaconDao,
    private val trackPointDao: TrackPointDao,
    private val remoteApi: BeaconRemoteApi,
) : BeaconUploadRepo {
    private val flushMutex = Mutex()

    // Sends eligible batches until none remain or the server pauses sharing.
    override suspend fun flush(activityId: Long): BeaconFlushResult = flushMutex.withLock {
        flushPendingPoints(activityId)
    }

    private suspend fun flushPendingPoints(activityId: Long): BeaconFlushResult {
        val beacon = beaconDao.getByActivityId(activityId) ?: return BeaconFlushResult.Ended
        if (beacon.status != LIVE_STATUS) return BeaconFlushResult.Paused
        while (true) {
            val cutoff = System.currentTimeMillis() - beacon.delaySeconds * MILLIS_PER_SECOND
            val batch = trackPointDao.getUploadBatch(beacon.planId, cutoff, UPLOAD_BATCH_SIZE)
            if (batch.isEmpty()) {
                if (trackPointDao.getPendingUploadCount(beacon.planId) == 0) {
                    return BeaconFlushResult.Drained
                }
                val oldestPending = trackPointDao.getOldestPendingUploadRecordedAt(beacon.planId)
                    ?: return BeaconFlushResult.Drained
                val nextEligibleAt = oldestPending + beacon.delaySeconds * MILLIS_PER_SECOND
                val delayMillis = (nextEligibleAt - System.currentTimeMillis())
                    .coerceAtLeast(MIN_RECHECK_DELAY_MS)
                return BeaconFlushResult.WaitingForDelay(delayMillis)
            }

            val uploadPoints = batch.map { it.toUploadPoint(beacon.showSpeed) }
            try {
                remoteApi.uploadPoints(beacon.remoteId, uploadPoints)
            } catch (exception: BeaconApiException) {
                when {
                    exception.statusCode == HTTP_CONFLICT -> return BeaconFlushResult.Paused
                    exception.statusCode == HTTP_GONE -> return markEnded(beacon.planId)
                    exception.statusCode == HTTP_UNAUTHORIZED -> throw exception
                    exception.statusCode == HTTP_TOO_MANY_REQUESTS ||
                        exception.statusCode == HTTP_REQUEST_TIMEOUT || exception.statusCode >= 500 -> throw exception
                    exception.statusCode in CLIENT_ERROR_RANGE -> Unit
                    else -> throw exception
                }
            }
            val uploadedAt = System.currentTimeMillis()
            val sequences = batch.mapNotNull { it.beaconSequence }
            trackPointDao.markUploaded(beacon.planId, sequences, uploadedAt)
            sequences.maxOrNull()?.let { beaconDao.markUploaded(beacon.planId, it, uploadedAt) }
        }
    }

    // Marks the local beacon ended after the server rejects its owner session.
    private suspend fun markEnded(planId: Long): BeaconFlushResult {
        beaconDao.markEnded(planId, System.currentTimeMillis())
        return BeaconFlushResult.Ended
    }
}

// Maps one Room row into the compact server point representation.
private fun com.you.plot.core.database.model.TrackPointEntity.toUploadPoint(showSpeed: Boolean) =
    BeaconUploadPoint(
        sequence = requireNotNull(beaconSequence),
        recordedAtMillis = recordedAtMillis,
        latitude = latitude,
        longitude = longitude,
        accuracyMeters = accuracyMeters,
        speedMetersPerSecond = speedMetersPerSecond.takeIf { showSpeed },
        bearingDegrees = bearingDegrees,
        altitudeMeters = altitudeMeters,
        batteryPercent = batteryPercent,
    )

private const val LIVE_STATUS = "live"
private const val UPLOAD_BATCH_SIZE = 50
private const val MILLIS_PER_SECOND = 1_000L
private const val MIN_RECHECK_DELAY_MS = 1_000L
private const val HTTP_REQUEST_TIMEOUT = 408
private const val HTTP_TOO_MANY_REQUESTS = 429
private const val HTTP_UNAUTHORIZED = 401
private const val HTTP_CONFLICT = 409
private const val HTTP_GONE = 410
private val CLIENT_ERROR_RANGE = 400..499
