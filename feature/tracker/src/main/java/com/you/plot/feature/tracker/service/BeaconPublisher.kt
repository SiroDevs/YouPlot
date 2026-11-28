package com.you.plot.feature.tracker.service

import com.you.plot.core.common.entity.GeoFix
import com.you.plot.core.common.entity.ActivityStatus
import com.you.plot.core.common.utils.TrackingLocationSamplingPolicy
import com.you.plot.core.data.network.BeaconApiException
import com.you.plot.core.database.daos.BeaconDao
import com.you.plot.core.domain.entity.ActivityActivity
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
    private val beaconStatsPublisher: BeaconStatsPublisher,
) {
    private var publisherJob: Job? = null
    private var statsJob: Job? = null
    private var publisherScope: CoroutineScope? = null
    private var lastStatsUpdateMillis = 0L
    @Volatile private var beaconIsLive = false
    private val cadenceMs = MutableStateFlow(DEFAULT_UPLOAD_CADENCE_MS)

    // Starts one cadence-aware publisher for the active activity.
    fun start(scope: CoroutineScope, activityId: Long) {
        stop()
        cadenceMs.value = DEFAULT_UPLOAD_CADENCE_MS
        publisherScope = scope
        lastStatsUpdateMillis = 0L
        publisherJob = scope.launch {
            beaconDao.observeByActivityId(activityId)
                .distinctUntilChangedBy { it?.status }
                .collectLatest { beacon ->
                    beaconIsLive = beacon?.status == LIVE_STATUS
                    if (!beaconIsLive) return@collectLatest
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
    fun onFix(fix: GeoFix, activity: ActivityActivity) {
        cadenceMs.value = TrackingLocationSamplingPolicy.uploadCadenceMillis(fix)
        if (!beaconIsLive || activity.status != ActivityStatus.IN_PROGRESS) return
        val scope = publisherScope ?: return
        val now = System.currentTimeMillis()
        if (now - lastStatsUpdateMillis < STATS_UPDATE_INTERVAL_MS || statsJob?.isActive == true) return
        lastStatsUpdateMillis = now
        statsJob = scope.launch {
            try {
                beaconStatsPublisher.publish(activity)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Unit
            }
        }
    }

    // Stops the foreground publisher when tracking service ends.
    fun stop() {
        publisherJob?.cancel()
        statsJob?.cancel()
        publisherJob = null
        statsJob = null
        publisherScope = null
        beaconIsLive = false
    }
}

private const val DEFAULT_UPLOAD_CADENCE_MS = 10_000L
private const val STATS_UPDATE_INTERVAL_MS = 60_000L
private const val INITIAL_RETRY_DELAY_MS = 2_000L
private const val MAX_RETRY_DELAY_MS = 60_000L
private const val LIVE_STATUS = "live"
