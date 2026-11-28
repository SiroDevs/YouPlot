package com.you.plot.core.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// Stores plan-scoped beacon state without account secrets.
@Entity(
    tableName = "beacons",
    foreignKeys = [
        ForeignKey(
            entity = PlanEntity::class,
            parentColumns = ["id"],
            childColumns = ["planId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["clientRef"], unique = true)],
)
data class BeaconEntity(
    @PrimaryKey val planId: Long,
    @ColumnInfo(defaultValue = "''") val clientRef: String,
    @ColumnInfo(defaultValue = "''") val ownerUserId: String,
    val remoteId: String,
    val slug: String,
    val shareUrl: String,
    val status: String,
    val createdAtMillis: Long,
    val expiresAtMillis: Long,
    val updatedAtMillis: Long,
    val lastUploadedSequence: Long,
    @ColumnInfo(defaultValue = "1") val nextSequence: Long,
    val showSpeed: Boolean,
    val delaySeconds: Int,
    @ColumnInfo(defaultValue = "'members'") val chatMode: String,
    @ColumnInfo(defaultValue = "1") val galleryEnabled: Boolean = true,
)
