package com.you.plot.core.domain.entity

// Holds the safe local fields needed to show one beacon in the dashboard.
data class BeaconDashboardItem(
    val activityId: Long,
    val planId: Long,
    val routeId: Long,
    val activityStatus: String,
    val startedAtMillis: Long?,
    val beaconStatus: String,
    val createdAtMillis: Long,
    val expiresAtMillis: Long,
    val shareUrl: String?,
)
