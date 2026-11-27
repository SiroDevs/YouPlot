package com.you.plot.core.data.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.you.plot.core.domain.repos.BeaconFlushResult
import com.you.plot.core.domain.usecase.tracker.FlushBeaconPointsUseCase
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException

// Retries a durable beacon upload queue after connectivity returns.
@HiltWorker
class BeaconFlushWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted parameters: WorkerParameters,
    private val flushBeaconPoints: FlushBeaconPointsUseCase,
) : CoroutineWorker(context, parameters) {
    // Drains pending batches or asks WorkManager to retry after delay or failure.
    override suspend fun doWork(): Result {
        val activityId = inputData.getLong(INPUT_ACTIVITY_ID, INVALID_ACTIVITY_ID)
        if (activityId <= 0L) return Result.failure()
        return try {
            when (flushBeaconPoints(activityId)) {
                BeaconFlushResult.WAITING_FOR_DELAY -> Result.retry()
                BeaconFlushResult.DRAINED,
                BeaconFlushResult.PAUSED,
                BeaconFlushResult.ENDED -> Result.success()
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

const val INPUT_ACTIVITY_ID = "beacon_activity_id"
private const val INVALID_ACTIVITY_ID = -1L
