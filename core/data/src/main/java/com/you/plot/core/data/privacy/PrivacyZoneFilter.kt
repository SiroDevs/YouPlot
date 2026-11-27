package com.you.plot.core.data.privacy

import com.you.plot.core.common.entity.GeoFix
import com.you.plot.core.database.model.StartPointEntity
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// Applies device-only location exclusions before beacon sequence assignment.
object PrivacyZoneFilter {
    // Returns true when a fix falls within any enabled saved privacy radius.
    fun shouldHide(fix: GeoFix, zones: List<StartPointEntity>): Boolean =
        zones.any { zone ->
            distanceMeters(
                fix.latitude,
                fix.longitude,
                zone.latitude,
                zone.longitude,
            ) <= zone.privacyRadiusM.coerceAtLeast(MIN_RADIUS_METERS)
        }

    // Measures a great-circle distance between two geographic coordinates.
    private fun distanceMeters(latitudeA: Double, longitudeA: Double, latitudeB: Double, longitudeB: Double): Double {
        val latitudeDelta = Math.toRadians(latitudeB - latitudeA)
        val longitudeDelta = Math.toRadians(longitudeB - longitudeA)
        val latitudeHalfSine = sin(latitudeDelta / 2)
        val longitudeHalfSine = sin(longitudeDelta / 2)
        val haversine = latitudeHalfSine * latitudeHalfSine +
            cos(Math.toRadians(latitudeA)) * cos(Math.toRadians(latitudeB)) *
            longitudeHalfSine * longitudeHalfSine
        return EARTH_RADIUS_METERS * 2 * asin(sqrt(haversine.coerceIn(0.0, 1.0)))
    }
}

private const val EARTH_RADIUS_METERS = 6_371_000.0
private const val MIN_RADIUS_METERS = 1
