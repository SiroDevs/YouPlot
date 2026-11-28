package com.you.plot.feature.tracker.service

import android.app.NotificationManager
import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.you.plot.core.common.utils.NotifConstants
import java.util.concurrent.TimeUnit

// Schedules one durable live-duration reminder for each plan beacon.
class BeaconLiveReminderScheduler(private val context: Context) {
    // Keeps an existing timer through service restarts and coalesces state observations.
    fun schedule(planId: Long, activityId: Long) {
        val request = OneTimeWorkRequestBuilder<BeaconLiveReminderWorker>()
            .setInputData(workDataOf(INPUT_PLAN_ID to planId, INPUT_ACTIVITY_ID to activityId))
            .setInitialDelay(LIVE_REMINDER_HOURS, TimeUnit.HOURS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            workName(planId),
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    // Cancels the timer and any visible reminder after sharing pauses or ends.
    fun cancel(planId: Long) {
        WorkManager.getInstance(context).cancelUniqueWork(workName(planId))
        context.getSystemService(NotificationManager::class.java)
            .cancel(NotifConstants.NOTIF_BEACON_REMINDER_ID)
    }

    private fun workName(planId: Long) = WORK_NAME_PREFIX + planId
}

const val INPUT_PLAN_ID = "beacon_plan_id"
const val INPUT_ACTIVITY_ID = "beacon_activity_id"
private const val LIVE_REMINDER_HOURS = 4L
private const val WORK_NAME_PREFIX = "beacon-live-reminder-"
