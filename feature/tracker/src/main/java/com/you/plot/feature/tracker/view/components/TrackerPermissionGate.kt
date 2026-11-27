package com.you.plot.feature.tracker.view.components

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext

// Coordinates in-app explanations and runtime permissions needed for tracking.
@Composable
fun TrackerPermissionGate(
    isLoading: Boolean,
    hasActiveActivity: Boolean,
    locationPermissionGranted: Boolean,
    notificationPermissionGranted: Boolean,
    locationServicesEnabled: Boolean,
    showPermissionRationale: Boolean,
    onLocationPermissionResult: (Boolean) -> Unit,
    onNotificationPermissionResult: (Boolean) -> Unit,
    onLocationServicesResult: (Boolean) -> Unit,
    onShowPermissionRationale: () -> Unit,
    onDismissPermissionRationale: () -> Unit,
) {
    val context = LocalContext.current
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        onNotificationPermissionResult(granted)
        if (!granted && hasActiveActivity) onShowPermissionRationale()
    }
    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { permissions ->
        val preciseLocationGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
        onLocationPermissionResult(preciseLocationGranted)
        if (preciseLocationGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationPermissionGranted) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (!preciseLocationGranted && hasActiveActivity) {
            onShowPermissionRationale()
        }
    }
    val locationSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { onLocationServicesResult(context.isLocationEnabled()) }

    LaunchedEffect(isLoading, hasActiveActivity) {
        if (isLoading) return@LaunchedEffect
        val hasLocation = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val hasNotifications = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        onLocationPermissionResult(hasLocation)
        onNotificationPermissionResult(hasNotifications)
        onLocationServicesResult(context.isLocationEnabled())
        if (hasActiveActivity && (!hasLocation || !hasNotifications)) onShowPermissionRationale()
    }

    TrackerPermissionDialogs(
        showRationale = showPermissionRationale,
        locationServicesEnabled = locationServicesEnabled,
        locationPermissionGranted = locationPermissionGranted,
        onDismissRationale = onDismissPermissionRationale,
        onContinuePermissionRequest = {
            when {
                !locationPermissionGranted -> locationLauncher.launch(
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                )
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationPermissionGranted ->
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        },
        onOpenLocationSettings = {
            locationSettingsLauncher.launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        },
    )
}

// Checks whether GPS or network location is enabled on the device.
private fun Context.isLocationEnabled(): Boolean {
    val locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
    return locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
        locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
}
