package com.you.plot.feature.tracker.service

import com.you.plot.core.common.entity.GeoFix
import com.you.plot.core.common.utils.TrackingLocationSamplingPolicy
import com.you.plot.core.data.network.BeaconApiException
import com.you.plot.core.database.daos.BeaconDao
import com.you.plot.core.domain.usecase.tracker.FlushBeaconPointsUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

// Flushes beacon points in the foreground while WorkManager preserves offline recovery.
class BeaconPublisher @Inject constructor(
    private val beaconDao: BeaconDao,
    private val flushBeaconPoints: FlushBeaconPointsUseCase,
) {
    private var publisherJob: Job? = null
    private val cadenceMs = MutableStateFlow(DEFAULT_UPLOAD_CADENCE_MS)

    // Starts one cadence-aware publisher for the active activity.
    fun start(scope: CoroutineScope, activityId: Long) {
        stop()
        cadenceMs.value = DEFAULT_UPLOAD_CADENCE_MS
        publisherJob = scope.launch {
            beaconDao.observeByActivityId(activityId)
                .distinctUntilChangedBy { it?.status }
                .collectLatest { beacon ->
                    if (beacon?.status != LIVE_STATUS) return@collectLatest
                    var retryDelayMs = INITIAL_RETRY_DELAY_MS
                    var currentCadenceMs = cadenceMs.value
                    while (true) {
                        val updatedCadence = withTimeoutOrNull(currentCadenceMs) {
                            cadenceMs.first { it != currentCadenceMs }
                        }
                        if (updatedCadence != null) {
                            currentCadenceMs = updatedCadence
                            continue
                        }
                        try {
                            flushBeaconPoints(activityId)
                            retryDelayMs = INITIAL_RETRY_DELAY_MS
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (exception: Exception) {
                            val serverDelay = (exception as? BeaconApiException)?.retryAfterMillis
                            delay(maxOf(retryDelayMs, serverDelay ?: 0L))
                            retryDelayMs = (retryDelayMs * 2).coerceAtMost(MAX_RETRY_DELAY_MS)
                        }
                    }
                }
        }
    }

    // Updates the next foreground flush interval from the latest accepted fix.
    fun onFix(fix: GeoFix) {
        cadenceMs.value = TrackingLocationSamplingPolicy.uploadCadenceMillis(fix)
    }

    // Stops the foreground publisher when tracking service ends.
    fun stop() {
        publisherJob?.cancel()
        publisherJob = null
    }
}

private const val DEFAULT_UPLOAD_CADENCE_MS = 10_000L
private const val INITIAL_RETRY_DELAY_MS = 2_000L
private const val MAX_RETRY_DELAY_MS = 60_000L
private const val LIVE_STATUS = "live"
