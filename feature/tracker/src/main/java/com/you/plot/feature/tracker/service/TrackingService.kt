package com.you.plot.feature.tracker.service

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.you.plot.core.common.entity.ActivityStatus
import com.you.plot.core.common.entity.LatLng
import com.you.plot.core.common.utils.NotifConstants
import com.you.plot.core.common.utils.TrackingLocationSamplingPolicy
import com.you.plot.core.database.daos.BeaconDao
import com.you.plot.core.domain.repos.LocationRepo
import com.you.plot.core.domain.usecase.tracker.CompleteActivityUseCase
import com.you.plot.core.domain.usecase.tracker.GetActiveActivityUseCase
import com.you.plot.core.domain.usecase.tracker.PauseActivityUseCase
import com.you.plot.core.domain.usecase.tracker.ResumeActivityUseCase
import com.you.plot.core.domain.usecase.tracker.RecordTrackPointUseCase
import com.you.plot.core.domain.usecase.tracker.UpdateActivityLocationUseCase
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
@AndroidEntryPoint
class TrackingService : Service() {
    @Inject lateinit var locationRepository: LocationRepo
    @Inject lateinit var updateLocationUseCase: UpdateActivityLocationUseCase
    @Inject lateinit var getActiveActivityUseCase: GetActiveActivityUseCase
    @Inject lateinit var pauseActivityUseCase: PauseActivityUseCase
    @Inject lateinit var resumeActivityUseCase: ResumeActivityUseCase
    @Inject lateinit var recordTrackPointUseCase: RecordTrackPointUseCase
    @Inject lateinit var completeActivityUseCase: CompleteActivityUseCase
    @Inject lateinit var waypointController: TrackingWaypointController
    @Inject lateinit var beaconDao: BeaconDao
    @Inject lateinit var beaconPublisher: BeaconPublisher

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val autoPauseDetector = AutoPauseDetector()
    private val geoFixFilter = GeoFixFilter()
    private val activityMutex = Mutex()
    private val notifications by lazy { TrackingNotificationFactory(this, beaconDao) }
    private var trackingJob: Job? = null
    private var currentActivityId: Long? = null
    companion object {
        const val ACTION_START = "ACTION_START"
        const val ACTION_STOP = "ACTION_STOP"
        const val ACTION_PAUSE = "ACTION_PAUSE"
        const val ACTION_RESUME = "ACTION_RESUME"
        const val ACTION_ACKNOWLEDGE_STOP = "ACTION_ACKNOWLEDGE_STOP"
        const val ACTION_IGNORE_STOP = "ACTION_IGNORE_STOP"
        const val EXTRA_SESSION_ID = "activity_id"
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
            ACTION_ACKNOWLEDGE_STOP -> acknowledgeStop()
            ACTION_IGNORE_STOP -> ignoreStop()
            ACTION_STOP -> stopTracking()
            null -> restoreActivity()
            else -> stopService()
        }
        return START_STICKY
    }

    private fun restoreActivity() {
        serviceScope.launch {
            val activity = activityMutex.withLock {
                getActiveActivityUseCase()?.also(waypointController::restore)
            }
            when {
                activity == null -> stopService()
                activity.status == ActivityStatus.IN_PROGRESS -> startTracking(activity.id)
                else -> {
                    currentActivityId = activity.id
                    notifications.observeBeacon(activity.id, serviceScope)
                    notifications.show(getString(R.string.tracking_notification_paused))
                }
            }
        }
    }
    private fun startTracking(activityId: Long) {
        trackingJob?.cancel()
        currentActivityId = activityId
        notifications.observeBeacon(activityId, serviceScope)
        geoFixFilter.reset()
        trackingJob = serviceScope.launch {
            val activity = getActiveActivityUseCase()
            if (activity?.id != activityId) {
                stopService()
                return@launch
            }
            waypointController.restore(activity)
            if (activity.status != ActivityStatus.IN_PROGRESS) {
                notifications.show(getString(R.string.tracking_notification_paused))
                return@launch
            }

            try {
                beaconPublisher.start(serviceScope, activityId)
                locationRepository.getGeoFixUpdates(TrackingLocationSamplingPolicy.MOVING_INTERVAL_MS).collect { fix ->
                    if (!geoFixFilter.accept(fix)) return@collect
                    val location = LatLng(fix.latitude, fix.longitude)
                    val updated = activityMutex.withLock {
                        recordTrackPointUseCase(activityId, fix)
                        updateLocationUseCase(activityId, fix)
                        waypointController.onLocation(activityId, location)
                    }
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
                    beaconPublisher.onFix(fix, updated)

                    val pendingStop = updated.pendingStopWaypointId
                        ?.let { id -> updated.waypointProgress.firstOrNull { it.waypoint.id == id } }
                    if (pendingStop != null) {
                        notifications.showWaypointReminder(pendingStop.waypoint.name)
                    } else {
                        notifications.showActivityStats(
                            updated.distCovered,
                            updated.currentSpeed,
                            updated.estimatedCompletion,
                        )
                    }

                    val speedKmh = fix.speedMetersPerSecond?.times(3.6)
                    if (speedKmh != null && autoPauseDetector.shouldPause(speedKmh)) handlePause()
                    else if (speedKmh == null) autoPauseDetector.reset()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: SecurityException) {
                notifications.show(getString(R.string.tracking_notification_location_permission))
            }
        }
    }

    private fun acknowledgeStop() {
        serviceScope.launch {
            activityMutex.withLock {
                getActiveActivityUseCase()?.let { waypointController.acknowledge(it) }
            }
        }
    }
    private fun ignoreStop() {
        serviceScope.launch {
            activityMutex.withLock {
                getActiveActivityUseCase()?.let { waypointController.ignore(it) }
            }
        }
    }
    private fun handlePause() {
        trackingJob?.cancel()
        autoPauseDetector.reset()
        serviceScope.launch {
            val activity = activityMutex.withLock {
                val activityId = currentActivityId ?: getActiveActivityUseCase()?.id
                if (activityId != null) pauseActivityUseCase(activityId)
                getActiveActivityUseCase()
            }
            if (activity == null) stopService()
            else notifications.show(getString(R.string.tracking_notification_paused))
        }
    }
    private fun handleResume() {
        serviceScope.launch {
            val activity = activityMutex.withLock {
                getActiveActivityUseCase()?.also { resumeActivityUseCase(it.id) }
            }
            if (activity == null) stopService() else startTracking(activity.id)
        }
    }
    private fun stopTracking() {
        trackingJob?.cancel()
        serviceScope.launch {
            activityMutex.withLock {
                getActiveActivityUseCase()?.let { completeActivityUseCase(it.id) }
            }
            stopService()
        }
    }
    private fun stopService() {
        beaconPublisher.stop()
        notifications.stopObservingBeacon()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}
