package com.you.plot.core.data.impls

import com.you.plot.core.common.entity.GeoFix
import com.you.plot.core.database.AppDatabase
import com.you.plot.core.database.model.TrackPointEntity
import com.you.plot.core.domain.repos.TrackPointRepo
import javax.inject.Inject

// Persists complete service fixes in a per-activity sequence.
class TrackPointRepoImpl @Inject constructor(
    private val database: AppDatabase,
) : TrackPointRepo {
    override suspend fun record(activityId: Long, fix: GeoFix): Long =
        database.trackPointDao().insertNext(fix.toEntity(activityId))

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
