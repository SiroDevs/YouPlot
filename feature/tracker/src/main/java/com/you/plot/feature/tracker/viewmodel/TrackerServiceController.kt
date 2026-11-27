package com.you.plot.feature.tracker.viewmodel

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.you.plot.feature.tracker.service.TrackingService
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

// Sends foreground tracking actions through the Android service lifecycle.
class TrackerServiceController @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    // Starts location tracking for one persisted activity.
    fun start(activityId: Long) {
        val intent = Intent(context, TrackingService::class.java).apply {
            action = TrackingService.ACTION_START
            putExtra(TrackingService.EXTRA_SESSION_ID, activityId)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    // Sends a pause, resume, stop, or waypoint reminder action.
    fun send(action: String) {
        context.startService(Intent(context, TrackingService::class.java).apply { this.action = action })
    }
}
