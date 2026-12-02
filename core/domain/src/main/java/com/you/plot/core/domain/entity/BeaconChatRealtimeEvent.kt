package com.you.plot.core.domain.entity

// Carries private beacon chat updates from the Realtime channel.
sealed interface BeaconChatRealtimeEvent {
    data object Connected : BeaconChatRealtimeEvent
    data object Disconnected : BeaconChatRealtimeEvent
    data class MessageReceived(val message: BeaconChatMessage) : BeaconChatRealtimeEvent
    data class MessageDeleted(val messageId: String) : BeaconChatRealtimeEvent
}
