package com.you.plot.core.data.impls

import androidx.room.withTransaction
import com.you.plot.core.common.entity.GeoFix
import com.you.plot.core.common.entity.LatLng
import com.you.plot.core.common.utils.TrackingLocationSamplingPolicy
import com.you.plot.core.data.privacy.PrivacyZoneFilter
import com.you.plot.core.database.AppDatabase
import com.you.plot.core.database.daos.StartPointDao
import com.you.plot.core.database.model.TrackPointEntity
import com.you.plot.core.domain.repos.BeaconFlushScheduler
import com.you.plot.core.domain.repos.TrackPointRepo
import javax.inject.Inject

// Persists complete service fixes in a per-activity sequence.
class TrackPointRepoImpl @Inject constructor(
    private val database: AppDatabase,
    private val startPointDao: StartPointDao,
    private val beaconFlushScheduler: BeaconFlushScheduler,
) : TrackPointRepo {
    override suspend fun getLatestUploadedPoint(activityId: Long): LatLng? =
        database.trackPointDao().getLatestUploadedPoint(activityId)?.let {
            LatLng(it.latitude, it.longitude)
        }

    // Saves full-fidelity fixes and excludes privacy-zone points from beacon upload.
    override suspend fun record(activityId: Long, fix: GeoFix): Long {
        val sequence = database.withTransaction {
            val hidden = PrivacyZoneFilter.shouldHide(fix, startPointDao.getPrivacyZones())
            val trackPoints = database.trackPointDao()
            val beacon = database.beaconDao().getByActivityId(activityId)
                ?.takeIf { it.status == LIVE_STATUS }
            val activitySequence = trackPoints.getNextSequence(activityId)
            val beaconSequence = if (beacon == null || hidden) null else {
                val nextSequence = beaconDaoSequence(beacon.planId)
                nextSequence
            }
            val insertedId = trackPoints.insert(
                fix.toEntity(activityId).copy(
                    sequence = activitySequence,
                    beaconActivityId = null,
                    beaconSequence = beaconSequence,
                    beaconPlanId = beaconSequence?.let { beacon?.planId },
                    hidden = hidden,
                ),
            )
            check(insertedId != -1L) { "Track point sequence could not be saved." }
            activitySequence
        }
        if (database.beaconDao().getByActivityId(activityId)?.status == LIVE_STATUS) {
            beaconFlushScheduler.enqueue(
                activityId,
                TrackingLocationSamplingPolicy.uploadCadenceMillis(fix),
            )
        }
        return sequence
    }

    private suspend fun beaconDaoSequence(planId: Long): Long {
        val beaconDao = database.beaconDao()
        val sequence = maxOf(
            beaconDao.getNextSequence(planId) ?: 1L,
            database.trackPointDao().getNextBeaconSequence(planId),
        )
        beaconDao.advanceSequence(planId, sequence)
        return sequence
    }

    // Maps every captured fix field into the local breadcrumb row.
    private fun GeoFix.toEntity(activityId: Long) = TrackPointEntity(
        activityId = activityId,
        sequence = 0L,
        recordedAtMillis = recordedAtMillis,
        latitude = latitude,
        longitude = longitude,
        accuracyMeters = accuracyMeters,
        speedMetersPerSecond = speedMetersPerSecond,
        bearingDegrees = bearingDegrees,
        altitudeMeters = altitudeMeters,
        batteryPercent = batteryPercent,
    )
}

private const val LIVE_STATUS = "live"
