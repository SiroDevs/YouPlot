package com.you.plot.core.data.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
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
    @ApplicationContext private val context: Context,
) : BeaconFlushScheduler {
    // Keeps concurrent fixes coalesced into the same durable drain request.
    override fun enqueue(activityId: Long, initialDelayMs: Long) {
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
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK_NAME_PREFIX + activityId,
            ExistingWorkPolicy.KEEP,
            requestBuilder.build(),
        )
    }
}

private const val WORK_NAME_PREFIX = "beacon-flush-"
