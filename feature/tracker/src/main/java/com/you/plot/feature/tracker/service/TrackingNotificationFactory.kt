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
import com.you.plot.feature.tracker.R
import com.you.plot.feature.tracker.view.screen.BeaconShareActivity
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
    @Volatile private var beaconStatus: String? = null
    @Volatile private var activityId: Long? = null
    private var beaconObservation: Job? = null

    // Observes beacon lifecycle state and refreshes notification actions.
    fun observeBeacon(activityId: Long, scope: CoroutineScope) {
        beaconObservation?.cancel()
        this.activityId = activityId
        beaconObservation = scope.launch {
            beaconDao.observeByActivityId(activityId).collect { beacon ->
                beaconStatus = beacon?.status
                showBeaconStatus(beaconStatus)
            }
        }
    }

    // Stops watching beacon state when the tracking service shuts down.
    fun stopObservingBeacon() {
        beaconObservation?.cancel()
        beaconObservation = null
        beaconStatus = null
        activityId = null
    }

    fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        val channel = NotificationChannel(
            NotifConstants.CHANNEL_TRACKING_ID,
            context.getString(R.string.tracking_notification_channel),
            NotificationManager.IMPORTANCE_LOW,
        )
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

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
        val currentActivityId = activityId
        if (currentActivityId != null && beaconStatus in ACTIVE_BEACON_STATUSES) {
            builder
                .setSubText(context.getString(beaconStatusLabel(beaconStatus)))
                .addAction(
                    android.R.drawable.ic_menu_share,
                    context.getString(R.string.tracking_notification_share_beacon),
                    shareBeaconIntent(currentActivityId),
                )
                .addAction(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    context.getString(R.string.tracking_notification_stop_beacon),
                    stopBeaconIntent(currentActivityId),
                )
        } else if (beaconStatus == ENDED_BEACON_STATUS) {
            builder.setSubText(context.getString(R.string.tracking_notification_beacon_ended))
        }
        return builder.build()
    }

    fun show(contentText: String) {
        context.getSystemService(NotificationManager::class.java)
            .notify(NotifConstants.NOTIF_TRACKING_ID, build(contentText))
    }

    fun showActivityStats(distanceKm: Double, speedKmh: Double, etaMs: Long?) {
        val eta = etaMs?.let {
            val time = DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(Date(it))
            context.getString(R.string.tracking_notification_eta, time)
        }.orEmpty()
        show(context.getString(R.string.tracking_notification_stats, distanceKm, speedKmh, eta))
    }

    fun showWaypointReminder(name: String) {
        show(context.getString(R.string.tracking_notification_waypoint, name))
    }

    // Replaces notification content when beacon sharing changes state.
    private fun showBeaconStatus(status: String?) {
        if (status == null) return
        val message = when (status) {
            LIVE_BEACON_STATUS -> R.string.tracking_notification_beacon_live
            PAUSED_BEACON_STATUS -> R.string.tracking_notification_beacon_paused
            ENDED_BEACON_STATUS -> R.string.tracking_notification_beacon_ended
            else -> R.string.tracking_notification_active
        }
        show(context.getString(message))
    }

    // Creates a user-initiated sharesheet action without exposing the link in notification data.
    private fun shareBeaconIntent(activityId: Long): PendingIntent {
        val intent = Intent(context, BeaconShareActivity::class.java)
            .putExtra(BeaconShareActivity.EXTRA_ACTIVITY_ID, activityId)
        return PendingIntent.getActivity(
            context,
            REQUEST_SHARE_BEACON,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    // Creates a notification action that ends beacon publishing only.
    private fun stopBeaconIntent(activityId: Long): PendingIntent {
        val intent = Intent(context, BeaconStopSharingReceiver::class.java)
            .putExtra(BeaconStopSharingReceiver.EXTRA_ACTIVITY_ID, activityId)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_STOP_BEACON,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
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
        const val REQUEST_SHARE_BEACON = 13
        const val REQUEST_STOP_BEACON = 14
    }
}

private const val LIVE_BEACON_STATUS = "live"
private const val PAUSED_BEACON_STATUS = "paused"
private const val ENDED_BEACON_STATUS = "ended"
private val ACTIVE_BEACON_STATUSES = setOf(LIVE_BEACON_STATUS, PAUSED_BEACON_STATUS)
