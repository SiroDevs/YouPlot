package com.you.plot.core.database.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

// Stores ordered location breadcrumbs for an activity.
@Entity(
    tableName = "track_points",
    primaryKeys = ["activityId", "sequence"],
    foreignKeys = [
        ForeignKey(
            entity = ActivityEntity::class,
            parentColumns = ["id"],
            childColumns = ["activityId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index(value = ["activityId", "recordedAtMillis"])],
)
data class TrackPointEntity(
    val activityId: Long,
    val sequence: Long,
    val recordedAtMillis: Long,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float?,
    val speedMetersPerSecond: Float?,
    val bearingDegrees: Float?,
    val altitudeMeters: Double?,
    val batteryPercent: Int?,
    val uploadedAtMillis: Long? = null,
)
