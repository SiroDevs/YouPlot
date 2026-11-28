package com.you.plot.core.database.model

import androidx.room.ColumnInfo

// Projects the joined beacon and activity fields used by owner history.
data class BeaconDashboardRow(
    @ColumnInfo(name = "activityId") val activityId: Long,
    @ColumnInfo(name = "planId") val planId: Long,
    @ColumnInfo(name = "routeId") val routeId: Long,
    @ColumnInfo(name = "activityStatus") val activityStatus: String,
    @ColumnInfo(name = "startedAtMillis") val startedAtMillis: Long?,
    @ColumnInfo(name = "beaconStatus") val beaconStatus: String,
    @ColumnInfo(name = "createdAtMillis") val createdAtMillis: Long,
    @ColumnInfo(name = "expiresAtMillis") val expiresAtMillis: Long,
    @ColumnInfo(name = "shareUrl") val shareUrl: String,
)
