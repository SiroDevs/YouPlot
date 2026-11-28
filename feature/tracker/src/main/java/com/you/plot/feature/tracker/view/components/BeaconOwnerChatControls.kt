package com.you.plot.feature.tracker.view.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.you.plot.core.domain.entity.BeaconChatMessage
import com.you.plot.core.domain.entity.BeaconChatMode
import com.you.plot.feature.tracker.R
import com.you.plot.feature.tracker.utils.TrackerBeaconUiState

// Shows owner replies and moderation controls during a live beacon.
@Composable
fun BeaconOwnerChatControls(
    beacon: TrackerBeaconUiState,
    messages: List<BeaconChatMessage>,
    isLoading: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    onSend: (String) -> Unit,
    onModerate: (String, String) -> Unit,
    onSetMode: (BeaconChatMode) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    var body by rememberSaveable { mutableStateOf("") }
    var showModes by remember { mutableStateOf(false) }
    val canSend = beacon.status == "live" && beacon.chatMode != BeaconChatMode.OFF

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(3.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.beacon_chat_title), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = { open = !open }) {
                    Text(stringResource(if (open) R.string.beacon_chat_close else R.string.beacon_chat_open))
                }
            }
            if (open) {
                val shimmer by rememberInfiniteTransition(label = "beacon-chat-loading")
                    .animateFloat(0.25f, 0.7f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "chat-skeleton")
                Text(stringResource(R.string.beacon_chat_mode_label))
                Button(onClick = { showModes = true }, enabled = beacon.status != "ended" && !isLoading) {
                    Text(stringResource(chatModeLabel(beacon.chatMode)))
                }
                DropdownMenu(expanded = showModes, onDismissRequest = { showModes = false }) {
                    BeaconChatMode.entries.forEach { mode ->
                        DropdownMenuItem(
                            text = { Text(stringResource(chatModeLabel(mode))) },
                            onClick = { onSetMode(mode); showModes = false },
                            enabled = beacon.status != "ended" && !isLoading,
                        )
                    }
                }
                TextButton(onClick = onRefresh, enabled = !isLoading) {
                    Text(stringResource(if (isLoading) R.string.beacon_chat_loading else R.string.beacon_chat_refresh))
                }
                if (beacon.status == "ended") Text(stringResource(R.string.beacon_chat_ended))
                else if (beacon.status == "paused") Text(stringResource(R.string.beacon_chat_paused))
                else if (beacon.chatMode == BeaconChatMode.OFF) Text(stringResource(R.string.beacon_chat_closed))
                if (messages.isEmpty() && isLoading) repeat(SKELETON_ROWS) { BeaconChatSkeleton(shimmer) }
                else if (messages.isEmpty()) Text(stringResource(R.string.beacon_chat_empty))
                messages.forEach { message -> OwnerChatMessage(message, onModerate) }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                BeaconOwnerQuickReplies(enabled = canSend && !isLoading, onSend = onSend)
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it.take(MAX_CHAT_LENGTH) },
                    label = { Text(stringResource(R.string.beacon_chat_message)) },
                    enabled = canSend && !isLoading,
                    maxLines = 3,
                )
                Button(
                    onClick = { onSend(body.trim()); body = "" },
                    enabled = canSend && !isLoading && body.isNotBlank(),
                ) { Text(stringResource(R.string.beacon_chat_send)) }
            }
        }
    }
}

@Composable
private fun BeaconChatSkeleton(shimmer: Float) {
    val skeletonColor = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        androidx.compose.foundation.layout.Box(
            Modifier.width(112.dp).height(10.dp).alpha(shimmer)
                .background(skeletonColor, RoundedCornerShape(3.dp)),
        )
        androidx.compose.foundation.layout.Box(
            Modifier.fillMaxWidth(0.82f).height(12.dp).alpha(shimmer)
                .background(skeletonColor, RoundedCornerShape(3.dp)),
        )
    }
}

@Composable
private fun OwnerChatMessage(message: BeaconChatMessage, onModerate: (String, String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("${message.senderName} · ${stringResource(senderLabel(message.senderKind))}", style = MaterialTheme.typography.labelMedium)
        Text(message.body, style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (message.senderKind == VIEWER_SENDER) {
                OutlinedButton(onClick = { onModerate(message.id, ACTION_MUTE) }) {
                    Text(stringResource(R.string.beacon_chat_mute))
                }
            }
            OutlinedButton(onClick = { onModerate(message.id, ACTION_DELETE) }) {
                Text(stringResource(R.string.beacon_chat_delete))
            }
        }
    }
}

private fun chatModeLabel(mode: BeaconChatMode): Int = when (mode) {
    BeaconChatMode.OFF -> R.string.beacon_chat_off
    BeaconChatMode.OWNER_ONLY -> R.string.beacon_chat_owner_only
    BeaconChatMode.MEMBERS -> R.string.beacon_chat_viewers
}

private fun senderLabel(senderKind: String): Int = if (senderKind == VIEWER_SENDER) {
    R.string.beacon_chat_viewer
} else {
    R.string.beacon_chat_owner
}

private const val VIEWER_SENDER = "viewer"
private const val ACTION_MUTE = "mute_message"
private const val ACTION_DELETE = "delete_message"
private const val MAX_CHAT_LENGTH = 500
private const val SKELETON_ROWS = 3
