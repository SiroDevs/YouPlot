package com.you.plot.feature.tracker.service

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import com.you.plot.core.common.utils.NotifConstants
import com.you.plot.core.domain.repos.BeaconChatRepo
import com.you.plot.feature.tracker.R
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

// Sends a selected owner quick reply from the tracking notification.
@AndroidEntryPoint
class BeaconQuickReplyReceiver : BroadcastReceiver() {
    @Inject lateinit var chatRepo: BeaconChatRepo

    // Sends only one of the localized quick replies and reports the result.
    override fun onReceive(context: Context, intent: Intent) {
        val activityId = intent.getLongExtra(EXTRA_ACTIVITY_ID, INVALID_ACTIVITY_ID)
        val reply = RemoteInput.getResultsFromIntent(intent)
            ?.getCharSequence(EXTRA_REPLY)
            ?.toString()
        val allowedReplies = context.resources.getStringArray(R.array.beacon_notification_quick_replies)
        if (activityId <= 0L || reply == null || !allowedReplies.contains(reply)) return

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val resultText = try {
                    chatRepo.sendMessage(activityId, reply)
                    R.string.beacon_notification_reply_sent
                } catch (_: Exception) {
                    R.string.beacon_notification_reply_failed
                }
                showResult(context, resultText)
            } finally {
                pendingResult.finish()
            }
        }
    }

    // Shows a short, dismissible confirmation for the reply request.
    private fun showResult(context: Context, messageId: Int) {
        val notification = NotificationCompat.Builder(context, NotifConstants.CHANNEL_TRACKING_ID)
            .setSmallIcon(android.R.drawable.ic_menu_send)
            .setContentTitle(context.getString(R.string.tracking_notification_title))
            .setContentText(context.getString(messageId))
            .setAutoCancel(true)
            .setTimeoutAfter(RESULT_NOTIFICATION_TIMEOUT_MILLIS)
            .build()
        context.getSystemService(NotificationManager::class.java)
            .notify(NotifConstants.NOTIF_BEACON_REPLY_ID, notification)
    }

    companion object {
        const val EXTRA_ACTIVITY_ID = "beacon_activity_id"
        const val EXTRA_REPLY = "beacon_quick_reply"
    }
}

private const val INVALID_ACTIVITY_ID = -1L
private const val RESULT_NOTIFICATION_TIMEOUT_MILLIS = 5_000L
