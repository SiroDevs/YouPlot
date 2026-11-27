package com.you.plot.core.data.impls

import android.annotation.SuppressLint
import android.content.Context
import android.os.BatteryManager
import android.location.Location
import android.os.Looper
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.you.plot.core.common.entity.LatLng
import com.you.plot.core.common.entity.GeoFix
import com.you.plot.core.domain.repos.LocationRepo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

class LocationRepoImpl @Inject constructor(
    @ApplicationContext private val context: Context,
) : LocationRepo {

    private val fusedClient: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context)

    @SuppressLint("MissingPermission")
    override fun getGeoFixUpdates(intervalMs: Long): Flow<GeoFix> = callbackFlow {
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
            .setWaitForAccurateLocation(false)
            .setMinUpdateIntervalMillis(intervalMs / 2)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { location ->
                    trySend(location.toGeoFix())
                }
            }
        }

        fusedClient.requestLocationUpdates(request, callback, Looper.getMainLooper())

        awaitClose { fusedClient.removeLocationUpdates(callback) }
    }

    @SuppressLint("MissingPermission")
    override suspend fun getLastKnownLocation(): LatLng? {
        val location = fusedClient.lastLocation.await() ?: return null
        return LatLng(location.latitude, location.longitude)
    }

    private fun Location.toGeoFix() = GeoFix(
        latitude = latitude,
        longitude = longitude,
        accuracyMeters = if (hasAccuracy()) accuracy else null,
        speedMetersPerSecond = if (hasSpeed()) speed else null,
        bearingDegrees = if (hasBearing()) bearing else null,
        altitudeMeters = if (hasAltitude()) altitude else null,
        recordedAtMillis = time,
        batteryPercent = currentBatteryPercent(),
    )

    // Reads a supported battery percentage for optional beacon telemetry.
    private fun currentBatteryPercent(): Int? {
        val batteryManager = context.getSystemService(BatteryManager::class.java) ?: return null
        return batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            .takeIf { it in 0..100 }
    }
}
