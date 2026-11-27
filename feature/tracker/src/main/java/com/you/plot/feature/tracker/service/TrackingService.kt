package com.you.plot.feature.tracker.service

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.you.plot.core.common.entity.ActivityStatus
import com.you.plot.core.common.entity.GeoFix
import com.you.plot.core.common.entity.LatLng
import com.you.plot.core.common.utils.NotifConstants
import com.you.plot.core.domain.repos.LocationRepo
import com.you.plot.core.domain.usecase.tracker.CompleteActivityUseCase
import com.you.plot.core.domain.usecase.tracker.GetActiveActivityUseCase
import com.you.plot.core.domain.usecase.tracker.PauseActivityUseCase
import com.you.plot.core.domain.usecase.tracker.ResumeActivityUseCase
import com.you.plot.core.domain.usecase.tracker.UpdateActivityLocationUseCase
import com.you.plot.core.domain.usecase.tracker.distanceTo
import com.you.plot.feature.tracker.R
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

@AndroidEntryPoint
class TrackingService : Service() {

    @Inject lateinit var locationRepository: LocationRepo
    @Inject lateinit var updateLocationUseCase: UpdateActivityLocationUseCase
    @Inject lateinit var getActiveActivityUseCase: GetActiveActivityUseCase
    @Inject lateinit var pauseActivityUseCase: PauseActivityUseCase
    @Inject lateinit var resumeActivityUseCase: ResumeActivityUseCase
    @Inject lateinit var completeActivityUseCase: CompleteActivityUseCase

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val autoPauseDetector = AutoPauseDetector()
    private val notifications by lazy { TrackingNotificationFactory(this) }
    private var trackingJob: Job? = null
    private var currentActivityId: Long? = null
    private var previousFix: GeoFix? = null

    companion object {
        const val ACTION_START = "ACTION_START"
        const val ACTION_STOP = "ACTION_STOP"
        const val ACTION_PAUSE = "ACTION_PAUSE"
        const val ACTION_RESUME = "ACTION_RESUME"
        const val EXTRA_SESSION_ID = "activity_id"
        private const val LOCATION_INTERVAL_MS = 5_000L
        private const val MAX_ACCURACY_METERS = 50f
        private const val MAX_SPEED_KMH = 200.0
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        notifications.createChannel()
        startForeground(
            NotifConstants.NOTIF_TRACKING_ID,
            notifications.build(getString(R.string.tracking_notification_active)),
        )

        when (intent?.action) {
            ACTION_START -> {
                val activityId = intent.getLongExtra(EXTRA_SESSION_ID, -1L)
                if (activityId > 0L) startTracking(activityId) else restoreActivity()
            }
            ACTION_PAUSE -> handlePause()
            ACTION_RESUME -> handleResume()
            ACTION_STOP -> stopTracking()
            null -> restoreActivity()
            else -> stopService()
        }
        return START_STICKY
    }

    private fun restoreActivity() {
        serviceScope.launch {
            val activity = getActiveActivityUseCase()
            when {
                activity == null -> stopService()
                activity.status == ActivityStatus.IN_PROGRESS -> startTracking(activity.id)
                else -> notifications.show(getString(R.string.tracking_notification_paused))
            }
        }
    }

    private fun startTracking(activityId: Long) {
        trackingJob?.cancel()
        currentActivityId = activityId
        previousFix = null
        trackingJob = serviceScope.launch {
            val activity = getActiveActivityUseCase()
            if (activity?.id != activityId) {
                stopService()
                return@launch
            }
            if (activity.status != ActivityStatus.IN_PROGRESS) {
                notifications.show(getString(R.string.tracking_notification_paused))
                return@launch
            }

            try {
                locationRepository.getGeoFixUpdates(LOCATION_INTERVAL_MS).collect { fix ->
                    if (!isUsableFix(fix)) return@collect
                    previousFix = fix
                    updateLocationUseCase(activityId, fix)

                    val updated = getActiveActivityUseCase()
                    if (updated == null || updated.id != activityId) {
                        stopService()
                        return@collect
                    }
                    if (updated.status == ActivityStatus.PAUSED) {
                        trackingJob?.cancel()
                        notifications.show(getString(R.string.tracking_notification_paused))
                        return@collect
                    }
                    if (updated.status != ActivityStatus.IN_PROGRESS) {
                        stopService()
                        return@collect
                    }

                    notifications.show(notificationStats(updated.currentSpeed, updated.distCovered, updated.estimatedCompletion))
                    val fixSpeed = fix.speedMetersPerSecond?.times(3.6)?.toDouble()
                    if (fixSpeed != null && autoPauseDetector.shouldPause(fixSpeed)) handlePause()
                    else if (fixSpeed == null) autoPauseDetector.reset()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: SecurityException) {
                notifications.show(getString(R.string.tracking_notification_location_permission))
            }
        }
    }

    private fun isUsableFix(fix: GeoFix): Boolean {
        if (fix.accuracyMeters?.let { it > MAX_ACCURACY_METERS } == true) return false
        if (fix.speedMetersPerSecond?.times(3.6)?.let { it > MAX_SPEED_KMH } == true) return false
        val previous = previousFix ?: return true
        val elapsedMs = fix.recordedAtMillis - previous.recordedAtMillis
        val distanceKm = LatLng(previous.latitude, previous.longitude)
            .distanceTo(LatLng(fix.latitude, fix.longitude))
        if (elapsedMs <= 0L) return distanceKm <= 0.05
        val speedKmh = distanceKm / (elapsedMs / 3_600_000.0)
        return speedKmh <= MAX_SPEED_KMH
    }

    private fun handlePause() {
        trackingJob?.cancel()
        autoPauseDetector.reset()
        serviceScope.launch {
            val activityId = currentActivityId ?: getActiveActivityUseCase()?.id
            if (activityId == null) {
                stopService()
                return@launch
            }
            pauseActivityUseCase(activityId)
            notifications.show(getString(R.string.tracking_notification_paused))
        }
    }

    private fun handleResume() {
        serviceScope.launch {
            val activity = getActiveActivityUseCase()
            if (activity == null) {
                stopService()
                return@launch
            }
            resumeActivityUseCase(activity.id)
            startTracking(activity.id)
        }
    }

    private fun stopTracking() {
        trackingJob?.cancel()
        serviceScope.launch {
            getActiveActivityUseCase()?.let { completeActivityUseCase(it.id) }
            stopService()
        }
    }

    private fun stopService() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notificationStats(speedKmh: Double, distanceKm: Double, etaMs: Long?): String {
        val eta = etaMs?.let {
            val formatted = DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(Date(it))
            getString(R.string.tracking_notification_eta, formatted)
        }.orEmpty()
        return getString(R.string.tracking_notification_stats, distanceKm, speedKmh, eta)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}
