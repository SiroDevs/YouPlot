package com.you.plot.feature.tracker.service

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.you.plot.core.database.daos.BeaconDao
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

// Posts a live-duration reminder only while the local beacon is still live and unexpired.
@HiltWorker
class BeaconLiveReminderWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted parameters: WorkerParameters,
    private val beaconDao: BeaconDao,
) : CoroutineWorker(context, parameters) {
    // Rechecks persistent beacon state because WorkManager can run after the owner pauses it.
    override suspend fun doWork(): Result {
        val planId = inputData.getLong(INPUT_PLAN_ID, INVALID_ID)
        val activityId = inputData.getLong(INPUT_ACTIVITY_ID, INVALID_ID)
        if (planId <= 0L || activityId <= 0L) return Result.failure()
        val beacon = beaconDao.getByPlanId(planId) ?: return Result.success()
        if (beacon.status != LIVE_STATUS || beacon.expiresAtMillis <= System.currentTimeMillis()) {
            return Result.success()
        }
        BeaconNotificationFactory(applicationContext).showLiveReminder(activityId)
        return Result.success()
    }
}

private const val INVALID_ID = -1L
private const val LIVE_STATUS = "live"
