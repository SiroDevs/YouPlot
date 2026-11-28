package com.you.plot.feature.tracker.service

import android.app.NotificationManager
import android.app.NotificationChannel
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.you.plot.core.common.utils.NotifConstants
import com.you.plot.feature.tracker.R
import com.you.plot.feature.tracker.view.screen.BeaconShareActivity

// Builds the companion notification for live beacon controls.
internal class BeaconNotificationFactory(private val context: Context) {
    // Shows share, stop and optional quick-reply actions within Android's action limit.
    fun show(activityId: Long, status: String, chatMode: String?) {
        if (status != LIVE_STATUS) dismissReminder()
        if (status !in ACTIVE_BEACON_STATUSES) {
            dismiss()
            return
        }
        val notification = NotificationCompat.Builder(context, NotifConstants.CHANNEL_TRACKING_ID)
            .setContentTitle(context.getString(R.string.beacon_notification_title))
            .setContentText(context.getString(statusLabel(status)))
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .setSilent(true)
            .addAction(
                android.R.drawable.ic_menu_share,
                context.getString(R.string.tracking_notification_share_beacon),
                shareIntent(activityId),
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                context.getString(R.string.tracking_notification_stop_beacon),
                stopIntent(activityId),
            )
        if (status == LIVE_STATUS && chatMode != CHAT_OFF_MODE) {
            notification.addAction(BeaconQuickReplyAction.create(context, activityId))
        }
        context.getSystemService(NotificationManager::class.java)
            .notify(NotifConstants.NOTIF_BEACON_ID, notification.build())
    }

    // Reminds the owner to review a beacon that has remained live for several hours.
    fun showLiveReminder(activityId: Long) {
        createReminderChannel()
        val notification = NotificationCompat.Builder(context, NotifConstants.CHANNEL_BEACON_REMINDER_ID)
            .setContentTitle(context.getString(R.string.beacon_notification_title))
            .setContentText(context.getString(R.string.beacon_notification_live_reminder))
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                context.getString(R.string.tracking_notification_stop_beacon),
                stopIntent(activityId),
            )
            .build()
        context.getSystemService(NotificationManager::class.java)
            .notify(NotifConstants.NOTIF_BEACON_REMINDER_ID, notification)
    }

    // Removes the companion notice after sharing ends or local beacon state is removed.
    fun dismiss() {
        context.getSystemService(NotificationManager::class.java)
            .cancel(NotifConstants.NOTIF_BEACON_ID)
        dismissReminder()
    }

    private fun dismissReminder() {
        context.getSystemService(NotificationManager::class.java)
            .cancel(NotifConstants.NOTIF_BEACON_REMINDER_ID)
    }

    private fun createReminderChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            NotifConstants.CHANNEL_BEACON_REMINDER_ID,
            context.getString(R.string.beacon_notification_reminder_channel),
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    // Opens the system sharesheet without placing the share URL in notification data.
    private fun shareIntent(activityId: Long): PendingIntent {
        val intent = Intent(context, BeaconShareActivity::class.java)
            .putExtra(BeaconShareActivity.EXTRA_ACTIVITY_ID, activityId)
        return PendingIntent.getActivity(
            context,
            REQUEST_SHARE_BEACON,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    // Ends only beacon sharing and retains the tracked activity.
    private fun stopIntent(activityId: Long): PendingIntent {
        val intent = Intent(context, BeaconStopSharingReceiver::class.java)
            .putExtra(BeaconStopSharingReceiver.EXTRA_ACTIVITY_ID, activityId)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_STOP_BEACON,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    // Maps persisted beacon state to its localized notification label.
    private fun statusLabel(status: String): Int = when (status) {
        PAUSED_STATUS -> R.string.tracking_notification_beacon_paused
        else -> R.string.tracking_notification_beacon_live
    }
}

private const val LIVE_STATUS = "live"
private const val PAUSED_STATUS = "paused"
private const val CHAT_OFF_MODE = "off"
private const val REQUEST_SHARE_BEACON = 13
private const val REQUEST_STOP_BEACON = 14
private val ACTIVE_BEACON_STATUSES = setOf(LIVE_STATUS, PAUSED_STATUS)
