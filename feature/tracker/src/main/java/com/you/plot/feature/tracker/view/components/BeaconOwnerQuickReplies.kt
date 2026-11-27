package com.you.plot.feature.tracker.view.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.you.plot.feature.tracker.R

// Sends a common owner update without typing a chat message.
@Composable
internal fun BeaconOwnerQuickReplies(enabled: Boolean, onSend: (String) -> Unit) {
    val replies = listOf(
        stringResource(R.string.beacon_chat_reply_ok),
        stringResource(R.string.beacon_chat_reply_late),
        stringResource(R.string.beacon_chat_reply_pickup),
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.beacon_chat_quick_replies), style = MaterialTheme.typography.labelMedium)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            replies.forEach { reply ->
                OutlinedButton(onClick = { onSend(reply) }, enabled = enabled) {
                    Text(reply)
                }
            }
        }
    }
}
