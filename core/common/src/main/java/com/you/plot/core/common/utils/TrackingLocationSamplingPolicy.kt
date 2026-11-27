package com.you.plot.core.common.utils

import com.you.plot.core.common.entity.GeoFix

// Selects a battery-aware location cadence from the latest device fix.
object TrackingLocationSamplingPolicy {
    const val MOVING_INTERVAL_MS = 5_000L
    const val SLOW_INTERVAL_MS = 10_000L
    const val STATIONARY_INTERVAL_MS = 30_000L
    const val LOW_BATTERY_INTERVAL_MS = 15_000L

    private const val LOW_BATTERY_PERCENT = 15
    private const val MOVING_SPEED_METERS_PER_SECOND = 3.0 / 3.6
    private const val STATIONARY_SPEED_METERS_PER_SECOND = 1.0 / 3.6

    // Returns the next location interval for the current movement and battery level.
    fun intervalMillis(fix: GeoFix): Long {
        if (fix.batteryPercent != null && fix.batteryPercent < LOW_BATTERY_PERCENT) {
            return LOW_BATTERY_INTERVAL_MS
        }

        val speed = fix.speedMetersPerSecond
            ?.takeIf { it.isFinite() && it >= 0f }
            ?.toDouble()
            ?: return MOVING_INTERVAL_MS

        return when {
            speed > MOVING_SPEED_METERS_PER_SECOND -> MOVING_INTERVAL_MS
            speed > STATIONARY_SPEED_METERS_PER_SECOND -> SLOW_INTERVAL_MS
            else -> STATIONARY_INTERVAL_MS
        }
    }

    // Selects a point batch flush cadence using the documented movement and battery bands.
    fun uploadCadenceMillis(fix: GeoFix): Long {
        if (fix.batteryPercent != null && fix.batteryPercent < LOW_BATTERY_PERCENT) {
            return LOW_BATTERY_UPLOAD_CADENCE_MS
        }

        val speed = fix.speedMetersPerSecond
            ?.takeIf { it.isFinite() && it >= 0f }
            ?.toDouble()
            ?: return MOVING_UPLOAD_CADENCE_MS

        return when {
            speed > MOVING_SPEED_METERS_PER_SECOND -> MOVING_UPLOAD_CADENCE_MS
            speed > STATIONARY_SPEED_METERS_PER_SECOND -> SLOW_UPLOAD_CADENCE_MS
            else -> STATIONARY_UPLOAD_CADENCE_MS
        }
    }
}

private const val MOVING_UPLOAD_CADENCE_MS = 10_000L
private const val SLOW_UPLOAD_CADENCE_MS = 15_000L
private const val STATIONARY_UPLOAD_CADENCE_MS = 30_000L
private const val LOW_BATTERY_UPLOAD_CADENCE_MS = 30_000L
