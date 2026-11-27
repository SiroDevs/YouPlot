package com.you.plot.app

import com.you.plot.core.common.entity.ActivityStatus
import com.you.plot.core.common.entity.GeoFix
import com.you.plot.core.common.entity.LatLng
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

    // Builds a realistic service location fix for rule checks.
    private fun fix(
        latitude: Double,
        longitude: Double,
        accuracy: Float = 5f,
        speed: Float = 3f,
        recordedAt: Long = 1_000L,
    ) = GeoFix(latitude, longitude, accuracy, speed, 0f, null, recordedAt)

    // Builds the saved home zone used by the privacy filter.
    private fun homeZone() = StartPointEntity(
        name = "Home",
        latitude = 0.0,
        longitude = 0.0,
        isPrivate = true,
        privacyRadiusM = 500,
    )
}
