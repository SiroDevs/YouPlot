package com.you.plot.core.domain.entity

// Defines the replay windows owners can select when ending a beacon.
object BeaconRetentionHours {
    const val DELETE_NOW = 0
    const val ONE_HOUR = 1
    const val ONE_DAY = 24
    const val SEVEN_DAYS = 168
    const val DEFAULT = SEVEN_DAYS

    val selectable = listOf(ONE_HOUR, ONE_DAY, SEVEN_DAYS)
}
