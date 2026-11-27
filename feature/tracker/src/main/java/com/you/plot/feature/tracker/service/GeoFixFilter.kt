package com.you.plot.feature.tracker.service

import com.you.plot.core.common.entity.GeoFix
import com.you.plot.core.common.entity.LatLng
import com.you.plot.core.domain.usecase.tracker.distanceTo

class GeoFixFilter(
    private val maxAccuracyMeters: Float = 50f,
    private val maxSpeedKmh: Double = 200.0,
) {
    private var previousFix: GeoFix? = null

    fun accept(fix: GeoFix): Boolean {
        if (!fix.latitude.isFinite() || fix.latitude !in -90.0..90.0) return false
        if (!fix.longitude.isFinite() || fix.longitude !in -180.0..180.0) return false
        if (fix.accuracyMeters?.let { !it.isFinite() || it < 0f || it > maxAccuracyMeters } == true) return false
        if (fix.speedMetersPerSecond?.let { !it.isFinite() || it < 0f || it * 3.6 > maxSpeedKmh } == true) return false

        val previous = previousFix
        if (previous != null) {
            val elapsedMs = fix.recordedAtMillis - previous.recordedAtMillis
            val distanceKm = LatLng(previous.latitude, previous.longitude)
                .distanceTo(LatLng(fix.latitude, fix.longitude))
            if (elapsedMs <= 0L && distanceKm > 0.05) return false
            if (elapsedMs > 0L && distanceKm / (elapsedMs / 3_600_000.0) > maxSpeedKmh) return false
        }

        previousFix = fix
        return true
    }

    fun reset() {
        previousFix = null
    }
}
