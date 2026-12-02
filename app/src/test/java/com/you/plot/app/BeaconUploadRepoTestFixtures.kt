package com.you.plot.app

import com.you.plot.core.database.daos.BeaconDao
import com.you.plot.core.database.daos.TrackPointDao
import com.you.plot.core.database.model.BeaconDashboardRow
import com.you.plot.core.database.model.BeaconEntity
import com.you.plot.core.database.model.TrackPointEntity
import com.you.plot.core.domain.entity.BeaconChatMode
import com.you.plot.core.domain.entity.BeaconCreateRequest
import com.you.plot.core.domain.entity.BeaconPublishStatus
import com.you.plot.core.domain.entity.BeaconShareLink
import com.you.plot.core.domain.entity.BeaconStats
import com.you.plot.core.domain.entity.BeaconUploadPoint
import com.you.plot.core.domain.repos.BeaconRemoteApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

internal const val TEST_ACTIVITY_ID = 42L
internal const val TEST_PLAN_ID = 24L

// Builds a local live beacon for upload-repository tests.
internal fun testLiveBeacon(delaySeconds: Int = 0, showSpeed: Boolean = true) = BeaconEntity(
    planId = TEST_PLAN_ID,
    clientRef = "plan:$TEST_PLAN_ID",
    ownerUserId = "owner-id",
    remoteId = "remote-id",
    slug = "test-slug",
    shareUrl = "https://example.test/b/test-slug",
    status = LIVE_STATUS,
    createdAtMillis = 0L,
    expiresAtMillis = Long.MAX_VALUE,
    updatedAtMillis = 0L,
    lastUploadedSequence = 0L,
    nextSequence = 1L,
    showSpeed = showSpeed,
    delaySeconds = delaySeconds,
    chatMode = BeaconChatMode.MEMBERS.value,
)

// Creates one queued beacon point with a selected sequence and timestamp.
internal fun testTrackPoint(sequence: Long, recordedAtMillis: Long) = TrackPointEntity(
    activityId = TEST_ACTIVITY_ID,
    sequence = sequence,
    beaconPlanId = TEST_PLAN_ID,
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

    override suspend fun getByPlanId(planId: Long) = beacon?.takeIf { it.planId == planId }

    override suspend fun getPlanIdForActivity(activityId: Long) = TEST_PLAN_ID

    // Observes the current beacon state.
    override fun observeByActivityId(activityId: Long): Flow<BeaconEntity?> = flowOf(beacon)

    // Replaces the current beacon state.
    override suspend fun upsert(beacon: BeaconEntity) { this.beacon = beacon }

    // Advances the last acknowledged beacon sequence.
    override suspend fun markUploaded(planId: Long, sequence: Long, updatedAtMillis: Long) {
        beacon?.let { current ->
            beacon = current.copy(lastUploadedSequence = maxOf(current.lastUploadedSequence, sequence))
        }
    }

    // Marks the local beacon ended.
    override suspend fun markEnded(planId: Long, updatedAtMillis: Long) {
        beacon = beacon?.copy(status = ENDED_STATUS)
    }

    // Replaces the current beacon row.
    override suspend fun update(beacon: BeaconEntity) { this.beacon = beacon }

    // Clears the current beacon row.
    override suspend fun deleteForPlan(planId: Long) { beacon = null }
    override suspend fun deleteAll() { beacon = null }
    override suspend fun getNextSequence(planId: Long) = beacon?.nextSequence
    override suspend fun advanceSequence(planId: Long, sequence: Long) = Unit
    override suspend fun recoverSequence(planId: Long, sequence: Long) = Unit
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
    override suspend fun getNextBeaconSequence(planId: Long) =
        (points.filter { it.beaconPlanId == planId }.mapNotNull { it.beaconSequence }.maxOrNull() ?: 0L) + 1L

    // Inserts each supplied point into the test queue.
    override suspend fun insertAll(points: List<TrackPointEntity>) = points.map { insert(it) }

    // Returns visible, delayed-eligible rows in sequence order.
    override suspend fun getUploadBatch(planId: Long, cutoffMillis: Long, limit: Int) = points
        .filter {
            it.beaconPlanId == planId && !it.hidden && it.uploadedAtMillis == null &&
                it.recordedAtMillis <= cutoffMillis
        }
        .sortedBy { it.beaconSequence }
        .take(limit)

    // Counts every visible pending point, including delayed points.
    override suspend fun getPendingUploadCount(planId: Long) = points.count {
        it.beaconPlanId == planId && !it.hidden && it.uploadedAtMillis == null
    }

    // Returns the oldest point that is still eligible for beacon upload.
    override suspend fun getOldestPendingUploadRecordedAt(planId: Long) = points
        .filter { it.beaconPlanId == planId && !it.hidden && it.uploadedAtMillis == null }
        .minOfOrNull { it.recordedAtMillis }

    // Marks the acknowledged sequence set as uploaded.
    override suspend fun markUploaded(planId: Long, sequences: List<Long>, uploadedAtMillis: Long) {
        points.indices.forEach { index ->
            val point = points[index]
            if (point.beaconPlanId == planId && point.beaconSequence in sequences) {
                points[index] = point.copy(uploadedAtMillis = uploadedAtMillis)
            }
        }
    }

    // Returns the newest previously uploaded point.
    override suspend fun getLatestUploadedPoint(activityId: Long) = points
        .filter { it.beaconPlanId == activityId && it.uploadedAtMillis != null }
        .maxByOrNull { it.uploadedAtMillis!! }

    // Removes all activity points from the test queue.
    override suspend fun deleteForActivity(activityId: Long) {
        points.removeAll { it.activityId == activityId }
    }

    // Clears beacon upload metadata while retaining activity breadcrumbs.
    override suspend fun clearBeaconAssociation(planId: Long) {
        points.indices.forEach { index ->
            if (points[index].beaconPlanId == planId) {
                points[index] = points[index].copy(
                    beaconActivityId = null,
                    beaconPlanId = null,
                    beaconSequence = null,
                    uploadedAtMillis = null,
                )
            }
        }
    }

    override suspend fun clearAllBeaconAssociations() {
        points.indices.forEach { index ->
            points[index] = points[index].copy(
                beaconActivityId = null,
                beaconPlanId = null,
                beaconSequence = null,
                uploadedAtMillis = null,
            )
        }
    }
}

// Captures outbound batches and can emulate a retryable server response.
internal class RecordingBeaconRemoteApi : BeaconRemoteApi {
    val batches = mutableListOf<List<BeaconUploadPoint>>()
    var failure: Exception? = null

    override suspend fun create(clientRef: String, request: BeaconCreateRequest) = error("Unexpected create")

    override suspend fun getLastSequence(beaconId: String) = 0L

    // Returns a fixed replacement link when reset is not the subject of a test.
    override suspend fun resetLink(beaconId: String) = BeaconShareLink("test-slug", "https://example.test/b/test-slug")

    // Accepts state updates without network access.
    override suspend fun setState(beaconId: String, status: BeaconPublishStatus, stats: BeaconStats?) = Unit

    // Accepts gallery visibility changes without network access.
    override suspend fun setGalleryVisibility(beaconId: String, enabled: Boolean) = Unit

    // Accepts stats-only updates without changing beacon state.
    override suspend fun updateStats(beaconId: String, stats: BeaconStats) = Unit

    // Accepts end requests without network access.
    override suspend fun end(beaconId: String, retentionHours: Int): Long? = null

    // Captures ordered points or throws the configured failure.
    override suspend fun uploadPoints(beaconId: String, points: List<BeaconUploadPoint>): Int {
        failure?.let { throw it }
        batches += points
        return points.size
    }
}

private const val LIVE_STATUS = "live"
private const val ENDED_STATUS = "ended"
