package com.you.plot.core.domain.entity

// Defines the broadcaster's supported viewer chat access modes.
enum class BeaconChatMode(val value: String) {
    OFF("off"),
    OWNER_ONLY("owner_only"),
    VIEWERS("viewers"),
}

// Carries one validated chat message for the tracker UI.
data class BeaconChatMessage(
    val id: String,
    val senderKind: String,
    val senderName: String,
    val body: String,
    val createdAt: String,
)
