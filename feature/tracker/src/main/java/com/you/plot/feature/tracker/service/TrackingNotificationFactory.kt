package com.you.plot.feature.tracker.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.you.plot.core.common.utils.NotifConstants
import com.you.plot.core.database.daos.BeaconDao
import com.you.plot.core.database.model.BeaconEntity
import com.you.plot.feature.tracker.R
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

// Builds and updates the persistent tracking notification.
class TrackingNotificationFactory(
    private val context: Context,
    private val beaconDao: BeaconDao,
) {
    private val beaconNotifications = BeaconNotificationFactory(context)
    private val liveReminderScheduler = BeaconLiveReminderScheduler(context)
    @Volatile private var beaconStatus: String? = null
    @Volatile private var beaconChatMode: String? = null
    @Volatile private var activityId: Long? = null
    private var beaconObservation: Job? = null
    private var reminderPlanId: Long? = null

    // Observes beacon lifecycle state and refreshes notification actions.
    fun observeBeacon(activityId: Long, scope: CoroutineScope) {
        beaconObservation?.cancel()
        this.activityId = activityId
        beaconObservation = scope.launch {
            beaconDao.observeByActivityId(activityId).collect { beacon ->
                updateLiveReminder(activityId, beacon)
                beaconStatus = beacon?.status
                beaconChatMode = beacon?.chatMode
                showBeaconStatus(beaconStatus)
            }
        }
    }

    // Stops watching beacon state when the tracking service shuts down.
    fun stopObservingBeacon() {
        beaconObservation?.cancel()
        beaconObservation = null
        beaconStatus = null
        beaconChatMode = null
        activityId = null
    }

    private fun updateLiveReminder(activityId: Long, beacon: BeaconEntity?) {
        val previousPlanId = reminderPlanId
        if (beacon?.status == LIVE_BEACON_STATUS) {
            if (previousPlanId != null && previousPlanId != beacon.planId) {
                liveReminderScheduler.cancel(previousPlanId)
            }
            if (beaconStatus != LIVE_BEACON_STATUS || previousPlanId != beacon.planId) {
                liveReminderScheduler.schedule(beacon.planId, activityId)
            }
            reminderPlanId = beacon.planId
            return
        }

        (beacon?.planId ?: previousPlanId)?.let(liveReminderScheduler::cancel)
        reminderPlanId = null
    }

    // Creates the low-importance channel used by both tracking notices.
    fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        val channel = NotificationChannel(
            NotifConstants.CHANNEL_TRACKING_ID,
            context.getString(R.string.tracking_notification_channel),
            NotificationManager.IMPORTANCE_LOW,
        )
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    // Builds the activity notification with its three tracking controls.
    fun build(contentText: String): Notification {
        val builder = NotificationCompat.Builder(context, NotifConstants.CHANNEL_TRACKING_ID)
            .setContentTitle(context.getString(R.string.tracking_notification_title))
            .setContentText(contentText)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .setSilent(true)
            .addAction(
                android.R.drawable.ic_media_pause,
                context.getString(R.string.tracking_notification_pause),
                serviceIntent(TrackingService.ACTION_PAUSE, REQUEST_PAUSE),
            )
            .addAction(
                android.R.drawable.ic_media_play,
                context.getString(R.string.tracking_notification_resume),
                serviceIntent(TrackingService.ACTION_RESUME, REQUEST_RESUME),
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                context.getString(R.string.tracking_notification_stop),
                serviceIntent(TrackingService.ACTION_STOP, REQUEST_STOP),
            )
        if (beaconStatus in ACTIVE_BEACON_STATUSES) {
            builder.setSubText(context.getString(beaconStatusLabel(beaconStatus)))
        } else if (beaconStatus == ENDED_BEACON_STATUS) {
            builder.setSubText(context.getString(R.string.tracking_notification_beacon_ended))
        }
        return builder.build()
    }

    // Updates the persistent activity notification.
    fun show(contentText: String) {
        context.getSystemService(NotificationManager::class.java)
            .notify(NotifConstants.NOTIF_TRACKING_ID, build(contentText))
    }

    // Formats the latest distance, speed and estimated arrival for the activity notice.
    fun showActivityStats(distanceKm: Double, speedKmh: Double, etaMs: Long?) {
        val eta = etaMs?.let {
            val time = DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(Date(it))
            context.getString(R.string.tracking_notification_eta, time)
        }.orEmpty()
        show(context.getString(R.string.tracking_notification_stats, distanceKm, speedKmh, eta))
    }

    // Posts the reached-waypoint reminder in the activity notice.
    fun showWaypointReminder(name: String) {
        show(context.getString(R.string.tracking_notification_waypoint, name))
    }

    // Replaces notification content when beacon sharing changes state.
    private fun showBeaconStatus(status: String?) {
        val currentActivityId = activityId
        if (status == null || currentActivityId == null) {
            beaconNotifications.dismiss()
            return
        }
        val message = when (status) {
            LIVE_BEACON_STATUS -> R.string.tracking_notification_beacon_live
            PAUSED_BEACON_STATUS -> R.string.tracking_notification_beacon_paused
            ENDED_BEACON_STATUS -> R.string.tracking_notification_beacon_ended
            else -> R.string.tracking_notification_active
        }
        show(context.getString(message))
        beaconNotifications.show(currentActivityId, status, beaconChatMode)
    }

    // Maps local beacon status into its localized notification label.
    private fun beaconStatusLabel(status: String?): Int = when (status) {
        PAUSED_BEACON_STATUS -> R.string.tracking_notification_beacon_paused
        else -> R.string.tracking_notification_beacon_live
    }

    private fun serviceIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, TrackingService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private companion object {
        const val REQUEST_PAUSE = 10
        const val REQUEST_RESUME = 11
        const val REQUEST_STOP = 12
    }
}

private const val LIVE_BEACON_STATUS = "live"
private const val PAUSED_BEACON_STATUS = "paused"
private const val ENDED_BEACON_STATUS = "ended"
private val ACTIVE_BEACON_STATUSES = setOf(LIVE_BEACON_STATUS, PAUSED_BEACON_STATUS)
