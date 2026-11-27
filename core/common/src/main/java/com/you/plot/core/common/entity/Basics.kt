package com.you.plot.core.common.entity

data class ElevationPoint(val dist: Double, val elevation: Double)

data class LatLng(val latitude: Double, val longitude: Double)

data class GeoFix(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float?,
    val speedMetersPerSecond: Float?,
    val bearingDegrees: Float?,
    val altitudeMeters: Double?,
    val recordedAtMillis: Long,
    val batteryPercent: Int? = null,
)

data class RouteCandidate(
    val id: Int,
    val waypoints: List<LatLng>,
    val elevationPoints: List<ElevationPoint>,
    val totalDist: Double,
    val elevationGain: Double,
    val elevationLoss: Double,
    val colorArgb: Long,
)
