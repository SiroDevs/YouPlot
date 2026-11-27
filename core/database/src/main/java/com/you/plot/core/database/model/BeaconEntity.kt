package com.you.plot.core.database.model

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

// Stores non-secret local state for a published beacon.
@Entity(
    tableName = "beacons",
    foreignKeys = [
        ForeignKey(
            entity = ActivityEntity::class,
            parentColumns = ["id"],
            childColumns = ["activityId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
)
data class BeaconEntity(
    @PrimaryKey val activityId: Long,
    val remoteId: String,
    val status: String,
    val createdAtMillis: Long,
    val expiresAtMillis: Long,
    val updatedAtMillis: Long,
    val lastUploadedSequence: Long,
    val showSpeed: Boolean,
    val delaySeconds: Int,
    @ColumnInfo(defaultValue = "'viewers'") val chatMode: String,
    @ColumnInfo(defaultValue = "1") val galleryEnabled: Boolean = true,
)
