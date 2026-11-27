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
import com.you.plot.feature.tracker.R
import java.text.DateFormat
import java.util.Date
import java.util.Locale

class TrackingNotificationFactory(private val context: Context) {

    fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        val channel = NotificationChannel(
            NotifConstants.CHANNEL_TRACKING_ID,
            context.getString(R.string.tracking_notification_channel),
            NotificationManager.IMPORTANCE_LOW,
        )
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun build(contentText: String): Notification =
        NotificationCompat.Builder(context, NotifConstants.CHANNEL_TRACKING_ID)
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
            .build()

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
