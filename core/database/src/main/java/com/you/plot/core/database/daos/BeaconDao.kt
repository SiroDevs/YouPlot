package com.you.plot.core.database.daos

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.you.plot.core.database.model.BeaconEntity
import kotlinx.coroutines.flow.Flow

// Reads and writes non-secret beacon state.
@Dao
interface BeaconDao {
    // Looks up the beacon attached to an activity.
    @Query("SELECT * FROM beacons WHERE activityId = :activityId")
    suspend fun getByActivityId(activityId: Long): BeaconEntity?

    // Observes the beacon attached to an activity.
    @Query("SELECT * FROM beacons WHERE activityId = :activityId")
    fun observeByActivityId(activityId: Long): Flow<BeaconEntity?>

    // Saves the latest beacon state for an activity.
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(beacon: BeaconEntity)

    // Updates the last successfully sent sequence.
    @Query("UPDATE beacons SET lastUploadedSequence = MAX(lastUploadedSequence, :sequence), updatedAtMillis = :updatedAtMillis WHERE activityId = :activityId")
    suspend fun markUploaded(activityId: Long, sequence: Long, updatedAtMillis: Long)

    // Marks a beacon ended after the remote API rejects its capability token.
    @Query("UPDATE beacons SET status = 'ended', updatedAtMillis = :updatedAtMillis WHERE activityId = :activityId")
    suspend fun markEnded(activityId: Long, updatedAtMillis: Long)

    // Updates a previously saved beacon.
    @Update
    suspend fun update(beacon: BeaconEntity)

    // Removes beacon state for an activity.
    @Query("DELETE FROM beacons WHERE activityId = :activityId")
    suspend fun deleteForActivity(activityId: Long)
}
