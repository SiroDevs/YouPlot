package com.you.plot.app

import com.you.plot.core.common.entity.ActivityStatus
import com.you.plot.core.common.entity.GeoFix
import com.you.plot.core.common.entity.LatLng
import com.you.plot.core.common.utils.TrackingLocationSamplingPolicy
import com.you.plot.core.data.network.parseRetryAfterMillis
import com.you.plot.core.data.privacy.PrivacyZoneFilter
import com.you.plot.core.database.model.StartPointEntity
import com.you.plot.core.domain.entity.ActivityActivity
import com.you.plot.core.domain.usecase.tracker.elapsedSecondsAt
import com.you.plot.core.domain.usecase.tracker.recalculate
import com.you.plot.feature.tracker.service.GeoFixFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Covers privacy filtering and timestamp-based location calculations.
class BeaconCoreRulesTest {
    // Hides a location fix inside a saved privacy radius.
    @Test
    fun privacyZoneHidesNearbyFix() {
        assertTrue(PrivacyZoneFilter.shouldHide(fix(0.004, 0.0), listOf(homeZone())))
    }

    // Keeps a location fix outside the configured privacy radius.
    @Test
    fun privacyZoneKeepsDistantFix() {
        assertFalse(PrivacyZoneFilter.shouldHide(fix(0.006, 0.0), listOf(homeZone())))
    }

    // Rejects inaccurate, excessive-speed, and physically impossible fixes.
    @Test
    fun geoFilterRejectsInvalidFixes() {
        val accuracyFilter = GeoFixFilter()
        assertFalse(accuracyFilter.accept(fix(0.0, 0.0, accuracy = 80f)))

        val speedFilter = GeoFixFilter()
        assertFalse(speedFilter.accept(fix(0.0, 0.0, speed = 60f)))

        val jumpFilter = GeoFixFilter()
        assertTrue(jumpFilter.accept(fix(0.0, 0.0, recordedAt = 1_000L)))
        assertFalse(jumpFilter.accept(fix(1.0, 1.0, recordedAt = 2_000L)))
    }

    // Resets the prior fix before a new activity begins.
    @Test
    fun geoFilterResetAcceptsNewActivityPosition() {
        val filter = GeoFixFilter()
        assertTrue(filter.accept(fix(0.0, 0.0, recordedAt = 1_000L)))
        filter.reset()
        assertTrue(filter.accept(fix(1.0, 1.0, recordedAt = 2_000L)))
    }

    // Subtracts pauses from elapsed time using the supplied timestamp.
    @Test
    fun elapsedTimeUsesStartAndPauseTimestamps() {
        val activity = ActivityActivity(
            planId = 1L,
            routeId = 1L,
            status = ActivityStatus.PAUSED,
            startedAt = 1_000L,
            pausedAt = 11_000L,
            pausedDurationMs = 2_000L,
        )

        assertEquals(8L, activity.elapsedSecondsAt(20_000L))
    }

    // Applies the measured speed and the location-derived distance to activity state.
    @Test
    fun recalculateKeepsMeasuredSpeedAndElapsedTime() {
        val activity = ActivityActivity(
            planId = 1L,
            routeId = 1L,
            startedAt = 1_000L,
            currentLocation = LatLng(0.0, 0.0),
        )

        val updated = activity.recalculate(LatLng(0.0, 1.0), 18.0, 3_600L)

        assertEquals(18.0, updated.currentSpeed, 0.0)
        assertEquals(3_600L, updated.elapsedTime)
        assertTrue(updated.distCovered > 111.0)
    }

    // Uses a five-second cadence while moving faster than three kilometers per hour.
    @Test
    fun samplingPolicyUsesMovingInterval() {
        assertEquals(5_000L, TrackingLocationSamplingPolicy.intervalMillis(fix(0.0, 0.0, speed = 1f)))
    }

    // Uses a ten-second cadence while walking or moving slowly.
    @Test
    fun samplingPolicyUsesSlowInterval() {
        assertEquals(10_000L, TrackingLocationSamplingPolicy.intervalMillis(fix(0.0, 0.0, speed = 0.5f)))
    }

    // Reduces stationary GPS work while retaining a periodic heartbeat.
    @Test
    fun samplingPolicyUsesStationaryInterval() {
        assertEquals(30_000L, TrackingLocationSamplingPolicy.intervalMillis(fix(0.0, 0.0, speed = 0.1f)))
    }

    // Uses the low-battery cadence regardless of movement speed.
    @Test
    fun samplingPolicyUsesLowBatteryInterval() {
        assertEquals(15_000L, TrackingLocationSamplingPolicy.intervalMillis(fix(
            0.0, 0.0, speed = 3f, battery = 14,
        )))
    }

    // Keeps the normal movement interval at the configured low-battery boundary.
    @Test
    fun samplingPolicyUsesNormalIntervalAtFifteenPercent() {
        assertEquals(5_000L, TrackingLocationSamplingPolicy.intervalMillis(fix(
            0.0, 0.0, speed = 3f, battery = 15,
        )))
    }

    // Batches moving points every ten seconds to reduce realtime message volume.
    @Test
    fun samplingPolicyUsesMovingUploadCadence() {
        assertEquals(10_000L, TrackingLocationSamplingPolicy.uploadCadenceMillis(fix(0.0, 0.0, speed = 1f)))
    }

    // Batches walking points every fifteen seconds.
    @Test
    fun samplingPolicyUsesSlowUploadCadence() {
        assertEquals(15_000L, TrackingLocationSamplingPolicy.uploadCadenceMillis(fix(0.0, 0.0, speed = 0.5f)))
    }

    // Sends stationary heartbeats every thirty seconds.
    @Test
    fun samplingPolicyUsesStationaryUploadCadence() {
        assertEquals(30_000L, TrackingLocationSamplingPolicy.uploadCadenceMillis(fix(0.0, 0.0, speed = 0.1f)))
    }

    // Keeps low-battery uploads to a thirty-second cadence.
    @Test
    fun samplingPolicyUsesLowBatteryUploadCadence() {
        assertEquals(30_000L, TrackingLocationSamplingPolicy.uploadCadenceMillis(fix(
            0.0, 0.0, speed = 3f, battery = 14,
        )))
    }

    // Keeps the normal upload cadence at the configured low-battery boundary.
    @Test
    fun samplingPolicyUsesNormalUploadCadenceAtFifteenPercent() {
        assertEquals(10_000L, TrackingLocationSamplingPolicy.uploadCadenceMillis(fix(
            0.0, 0.0, speed = 3f, battery = 15,
        )))
    }

    // Parses both standard Retry-After formats and ignores past deadlines.
    @Test
    fun retryAfterParsesSecondsAndDates() {
        assertEquals(30_000L, parseRetryAfterMillis("30", nowMillis = 0L))
        assertEquals(30_000L, parseRetryAfterMillis("Thu, 01 Jan 1970 00:00:30 GMT", nowMillis = 0L))
        assertEquals(0L, parseRetryAfterMillis("Thu, 01 Jan 1970 00:00:30 GMT", nowMillis = 30_000L))
    }

    // Builds a realistic service location fix for rule checks.
    private fun fix(
        latitude: Double,
        longitude: Double,
        accuracy: Float = 5f,
        speed: Float = 3f,
        recordedAt: Long = 1_000L,
        battery: Int? = 100,
    ) = GeoFix(latitude, longitude, accuracy, speed, 0f, null, recordedAt, battery)

    // Builds the saved home zone used by the privacy filter.
    private fun homeZone() = StartPointEntity(
        name = "Home",
        latitude = 0.0,
        longitude = 0.0,
        isPrivate = true,
        privacyRadiusM = 500,
    )
}
