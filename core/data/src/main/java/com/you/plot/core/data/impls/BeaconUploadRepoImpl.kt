package com.you.plot.core.data.impls

import com.you.plot.core.data.network.BeaconApiException
import com.you.plot.core.database.daos.BeaconDao
import com.you.plot.core.database.daos.TrackPointDao
import com.you.plot.core.domain.entity.BeaconUploadPoint
import com.you.plot.core.domain.repos.BeaconFlushResult
import com.you.plot.core.domain.repos.BeaconRemoteApi
import com.you.plot.core.domain.repos.BeaconTokenStore
import com.you.plot.core.domain.repos.BeaconUploadRepo
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

// Drains eligible points using the encrypted beacon capability token.
@Singleton
class BeaconUploadRepoImpl @Inject constructor(
    private val beaconDao: BeaconDao,
    private val trackPointDao: TrackPointDao,
    private val tokenStore: BeaconTokenStore,
    private val remoteApi: BeaconRemoteApi,
) : BeaconUploadRepo {
    private val flushMutex = Mutex()

    // Sends eligible batches until none remain or the server pauses sharing.
    override suspend fun flush(activityId: Long): BeaconFlushResult = flushMutex.withLock {
        flushPendingPoints(activityId)
    }

    private suspend fun flushPendingPoints(activityId: Long): BeaconFlushResult {
        val beacon = beaconDao.getByActivityId(activityId) ?: return BeaconFlushResult.ENDED
        if (beacon.status != LIVE_STATUS) return BeaconFlushResult.PAUSED
        val token = tokenStore.get(activityId)?.publishToken ?: return markEnded(activityId)

        while (true) {
            val cutoff = System.currentTimeMillis() - beacon.delaySeconds * MILLIS_PER_SECOND
            val batch = trackPointDao.getUploadBatch(activityId, cutoff, UPLOAD_BATCH_SIZE)
            if (batch.isEmpty()) {
                return if (trackPointDao.getPendingUploadCount(activityId) > 0) {
                    BeaconFlushResult.WAITING_FOR_DELAY
                } else {
                    BeaconFlushResult.DRAINED
                }
            }

            val uploadPoints = batch.map { it.toUploadPoint(beacon.showSpeed) }
            try {
                remoteApi.uploadPoints(token, uploadPoints)
            } catch (exception: BeaconApiException) {
                when {
                    exception.statusCode == HTTP_CONFLICT -> return BeaconFlushResult.PAUSED
                    exception.statusCode == HTTP_GONE || exception.statusCode == HTTP_UNAUTHORIZED ->
                        return markEnded(activityId)
                    exception.statusCode == HTTP_TOO_MANY_REQUESTS ||
                        exception.statusCode == HTTP_REQUEST_TIMEOUT || exception.statusCode >= 500 -> throw exception
                    else -> Unit
                }
            }
            val uploadedAt = System.currentTimeMillis()
            val sequences = batch.mapNotNull { it.beaconSequence }
            trackPointDao.markUploaded(activityId, sequences, uploadedAt)
            sequences.maxOrNull()?.let { beaconDao.markUploaded(activityId, it, uploadedAt) }
        }
    }

    // Marks the local beacon ended after its capability can no longer publish.
    private suspend fun markEnded(activityId: Long): BeaconFlushResult {
        beaconDao.markEnded(activityId, System.currentTimeMillis())
        return BeaconFlushResult.ENDED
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
private const val HTTP_REQUEST_TIMEOUT = 408
private const val HTTP_TOO_MANY_REQUESTS = 429
private const val HTTP_UNAUTHORIZED = 401
private const val HTTP_CONFLICT = 409
private const val HTTP_GONE = 410
