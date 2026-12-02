package com.you.plot.core.data.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkRequest
import com.you.plot.core.domain.repos.BeaconFlushScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

// Enqueues one network-connected drain per activity.
@Singleton
class WorkManagerBeaconFlushScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : BeaconFlushScheduler {
    // Keeps concurrent fixes coalesced into the same durable drain request.
    override fun enqueue(activityId: Long, initialDelayMs: Long) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            workName(activityId),
            ExistingWorkPolicy.KEEP,
            buildRequest(activityId, initialDelayMs),
        )
    }

    // Replaces delayed work when a paused beacon resumes.
    override fun enqueueNow(activityId: Long) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            workName(activityId),
            ExistingWorkPolicy.REPLACE,
            buildRequest(activityId, 0L),
        )
    }

    // Adds a privacy-delay retry after the currently running drain.
    override fun enqueueContinuation(activityId: Long, initialDelayMs: Long) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            workName(activityId),
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            buildRequest(activityId, initialDelayMs),
        )
    }

    // Builds a network-constrained request for one activity queue.
    private fun buildRequest(activityId: Long, initialDelayMs: Long): OneTimeWorkRequest {
        val requestBuilder = OneTimeWorkRequestBuilder<BeaconFlushWorker>()
            .setInputData(Data.Builder().putLong(INPUT_ACTIVITY_ID, activityId).build())
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build(),
            )
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                WorkRequest.MIN_BACKOFF_MILLIS,
                TimeUnit.MILLISECONDS,
            )
        if (initialDelayMs > 0L) requestBuilder.setInitialDelay(initialDelayMs, TimeUnit.MILLISECONDS)
        return requestBuilder.build()
    }

    // Returns the stable unique-work name for an activity.
    private fun workName(activityId: Long) = WORK_NAME_PREFIX + activityId
}

private const val WORK_NAME_PREFIX = "beacon-flush-"
