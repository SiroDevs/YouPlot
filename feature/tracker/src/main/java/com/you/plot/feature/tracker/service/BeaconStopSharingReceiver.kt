package com.you.plot.feature.tracker.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.you.plot.core.domain.entity.BeaconRetentionHours
import com.you.plot.core.domain.usecase.tracker.EndBeaconUseCase
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

// Ends beacon sharing when the broadcaster taps the notification action.
@AndroidEntryPoint
class BeaconStopSharingReceiver : BroadcastReceiver() {
    @Inject lateinit var endBeacon: EndBeaconUseCase

    // Performs the authenticated end request outside the receiver callback.
    override fun onReceive(context: Context, intent: Intent) {
        val activityId = intent.getLongExtra(EXTRA_ACTIVITY_ID, INVALID_ACTIVITY_ID)
        if (activityId <= 0L) return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                endBeacon(activityId, BeaconRetentionHours.DEFAULT)
            } catch (_: Exception) {
                Unit
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val EXTRA_ACTIVITY_ID = "beacon_activity_id"
    }
}

private const val INVALID_ACTIVITY_ID = -1L
