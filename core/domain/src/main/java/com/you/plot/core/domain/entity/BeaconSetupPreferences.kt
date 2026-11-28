package com.you.plot.core.domain.entity

// Stores the owner's reusable live-sharing choices.
data class BeaconSetupPreferences(
    val alias: String = "",
    val delaySeconds: Int = 0,
    val showSpeed: Boolean = true,
    val expiresInHours: Int = 24,
    val chatMode: BeaconChatMode = BeaconChatMode.MEMBERS,
)
