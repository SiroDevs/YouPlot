package com.you.plot.feature.tracker.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import com.you.plot.feature.tracker.R

// Creates the notification action for localized owner quick replies.
internal object BeaconQuickReplyAction {
    // Builds a direct-reply action with only the supported chat responses.
    fun create(context: Context, activityId: Long): NotificationCompat.Action {
        val remoteInput = RemoteInput.Builder(BeaconQuickReplyReceiver.EXTRA_REPLY)
            .setLabel(context.getString(R.string.beacon_chat_quick_replies))
            .setChoices(context.resources.getStringArray(R.array.beacon_notification_quick_replies))
            .setAllowFreeFormInput(false)
            .build()
        val intent = Intent(context, BeaconQuickReplyReceiver::class.java)
            .putExtra(BeaconQuickReplyReceiver.EXTRA_ACTIVITY_ID, activityId)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_BEACON_QUICK_REPLY,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        return NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_send,
            context.getString(R.string.beacon_chat_quick_replies),
            pendingIntent,
        )
            .addRemoteInput(remoteInput)
            .setAllowGeneratedReplies(false)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .build()
    }
}

private const val REQUEST_BEACON_QUICK_REPLY = 15
