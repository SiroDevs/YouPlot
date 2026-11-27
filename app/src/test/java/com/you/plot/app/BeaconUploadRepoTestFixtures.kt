package com.you.plot.app

import com.you.plot.core.database.daos.BeaconDao
import com.you.plot.core.database.daos.TrackPointDao
import com.you.plot.core.database.model.BeaconDashboardRow
import com.you.plot.core.database.model.BeaconEntity
import com.you.plot.core.database.model.TrackPointEntity
import com.you.plot.core.domain.entity.BeaconChatMode
import com.you.plot.core.domain.entity.BeaconCreateRequest
import com.you.plot.core.domain.entity.BeaconCredentials
import com.you.plot.core.domain.entity.BeaconPublishStatus
import com.you.plot.core.domain.entity.BeaconShareLink
import com.you.plot.core.domain.entity.BeaconStats
import com.you.plot.core.domain.entity.BeaconUploadPoint
import com.you.plot.core.domain.repos.BeaconRemoteApi
import com.you.plot.core.domain.repos.BeaconTokenStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

internal const val TEST_ACTIVITY_ID = 42L

// Builds a local live beacon for upload-repository tests.
internal fun testLiveBeacon(delaySeconds: Int = 0, showSpeed: Boolean = true) = BeaconEntity(
    activityId = TEST_ACTIVITY_ID,
    remoteId = "remote-id",
    status = LIVE_STATUS,
    createdAtMillis = 0L,
    expiresAtMillis = Long.MAX_VALUE,
    updatedAtMillis = 0L,
    lastUploadedSequence = 0L,
    showSpeed = showSpeed,
    delaySeconds = delaySeconds,
    chatMode = BeaconChatMode.VIEWERS.value,
)

// Builds private publish credentials for fake token storage.
internal fun testCredentials() = BeaconCredentials(
    remoteId = "remote-id",
    slug = "test-slug",
    shareUrl = "https://example.test/b/test-slug",
    publishToken = "publish-token",
    expiresAtMillis = Long.MAX_VALUE,
)

// Creates one queued beacon point with a selected sequence and timestamp.
internal fun testTrackPoint(sequence: Long, recordedAtMillis: Long) = TrackPointEntity(
    activityId = TEST_ACTIVITY_ID,
    sequence = sequence,
    beaconActivityId = TEST_ACTIVITY_ID,
    beaconSequence = sequence,
    recordedAtMillis = recordedAtMillis,
    latitude = 1.0,
    longitude = 2.0,
    accuracyMeters = 5f,
    speedMetersPerSecond = 2f,
    bearingDegrees = 90f,
    altitudeMeters = 10.0,
    batteryPercent = 80,
)

// Supplies beacon state and records acknowledgements for upload tests.
internal class FakeBeaconDao(var beacon: BeaconEntity?) : BeaconDao {
    // Keeps unused dashboard observation empty in this test fake.
    override fun observeDashboardRows(): Flow<List<BeaconDashboardRow>> = flowOf(emptyList())

    // Returns the requested beacon row.
    override suspend fun getByActivityId(activityId: Long) = beacon

    // Observes the current beacon state.
    override fun observeByActivityId(activityId: Long): Flow<BeaconEntity?> = flowOf(beacon)

    // Replaces the current beacon state.
    override suspend fun upsert(beacon: BeaconEntity) { this.beacon = beacon }

    // Advances the last acknowledged beacon sequence.
    override suspend fun markUploaded(activityId: Long, sequence: Long, updatedAtMillis: Long) {
        beacon?.let { current ->
            beacon = current.copy(lastUploadedSequence = maxOf(current.lastUploadedSequence, sequence))
        }
    }

    // Marks the local beacon ended.
    override suspend fun markEnded(activityId: Long, updatedAtMillis: Long) {
        beacon = beacon?.copy(status = ENDED_STATUS)
    }

    // Replaces the current beacon row.
    override suspend fun update(beacon: BeaconEntity) { this.beacon = beacon }

    // Clears the current beacon row.
    override suspend fun deleteForActivity(activityId: Long) { beacon = null }
}

// Mimics the ordered pending-point queries used by the upload repository.
internal class FakeTrackPointDao(val points: MutableList<TrackPointEntity>) : TrackPointDao {
    // Inserts one point into the test queue.
    override suspend fun insert(point: TrackPointEntity): Long {
        points.add(point)
        return points.size.toLong()
    }

    // Returns the next activity sequence.
    override suspend fun getNextSequence(activityId: Long) =
        (points.filter { it.activityId == activityId }.maxOfOrNull { it.sequence } ?: 0L) + 1L

    // Returns the next beacon sequence.
    override suspend fun getNextBeaconSequence(activityId: Long) =
        (points.filter { it.beaconActivityId == activityId }.mapNotNull { it.beaconSequence }.maxOrNull() ?: 0L) + 1L

    // Inserts each supplied point into the test queue.
    override suspend fun insertAll(points: List<TrackPointEntity>) = points.map { insert(it) }

    // Returns visible, delayed-eligible rows in sequence order.
    override suspend fun getUploadBatch(activityId: Long, cutoffMillis: Long, limit: Int) = points
        .filter {
            it.beaconActivityId == activityId && !it.hidden && it.uploadedAtMillis == null &&
                it.recordedAtMillis <= cutoffMillis
        }
        .sortedBy { it.beaconSequence }
        .take(limit)

    // Counts every visible pending point, including delayed points.
    override suspend fun getPendingUploadCount(activityId: Long) = points.count {
        it.beaconActivityId == activityId && !it.hidden && it.uploadedAtMillis == null
    }

    // Marks the acknowledged sequence set as uploaded.
    override suspend fun markUploaded(activityId: Long, sequences: List<Long>, uploadedAtMillis: Long) {
        points.indices.forEach { index ->
            val point = points[index]
            if (point.beaconActivityId == activityId && point.beaconSequence in sequences) {
                points[index] = point.copy(uploadedAtMillis = uploadedAtMillis)
            }
        }
    }

    // Returns the newest previously uploaded point.
    override suspend fun getLatestUploadedPoint(activityId: Long) = points
        .filter { it.beaconActivityId == activityId && it.uploadedAtMillis != null }
        .maxByOrNull { it.uploadedAtMillis!! }

    // Removes all activity points from the test queue.
    override suspend fun deleteForActivity(activityId: Long) {
        points.removeAll { it.activityId == activityId }
    }

    // Clears beacon upload metadata while retaining activity breadcrumbs.
    override suspend fun clearBeaconAssociation(activityId: Long) {
        points.indices.forEach { index ->
            if (points[index].beaconActivityId == activityId) {
                points[index] = points[index].copy(
                    beaconActivityId = null,
                    beaconSequence = null,
                    uploadedAtMillis = null,
                )
            }
        }
    }
}

// Returns one configured token for the test activity.
internal class FakeBeaconTokenStore(private val credentials: BeaconCredentials) : BeaconTokenStore {
    // Saves no state because test credentials are fixed.
    override suspend fun save(activityId: Long, credentials: BeaconCredentials) = Unit

    // Returns the configured publish credentials.
    override suspend fun get(activityId: Long) = credentials

    // Keeps test credentials available after deletion requests.
    override suspend fun delete(activityId: Long) = Unit
}

// Captures outbound batches and can emulate a retryable server response.
internal class RecordingBeaconRemoteApi : BeaconRemoteApi {
    val batches = mutableListOf<List<BeaconUploadPoint>>()
    var failure: Exception? = null

    // Returns fixed credentials when creation is not the subject of a test.
    override suspend fun create(request: BeaconCreateRequest) = testCredentials()

    // Returns a fixed replacement link when reset is not the subject of a test.
    override suspend fun resetLink(token: String) = BeaconShareLink("test-slug", "https://example.test/b/test-slug")

    // Accepts state updates without network access.
    override suspend fun setState(token: String, status: BeaconPublishStatus, stats: BeaconStats?) = Unit

    // Accepts end requests without network access.
    override suspend fun end(token: String, retentionHours: Int): Long? = null

    // Captures ordered points or throws the configured failure.
    override suspend fun uploadPoints(token: String, points: List<BeaconUploadPoint>): Int {
        failure?.let { throw it }
        batches += points
        return points.size
    }
}

private const val LIVE_STATUS = "live"
private const val ENDED_STATUS = "ended"
