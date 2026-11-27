package com.you.plot.core.database.daos

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.you.plot.core.database.model.TrackPointEntity

// Reads and writes ordered location breadcrumbs.
@Dao
interface TrackPointDao {
    // Adds one breadcrumb without replacing an existing sequence.
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(point: TrackPointEntity): Long

    // Finds the next sequence number for an activity.
    @Query("SELECT COALESCE(MAX(sequence), 0) + 1 FROM track_points WHERE activityId = :activityId")
    suspend fun getNextSequence(activityId: Long): Long

    // Finds the next upload sequence for one live beacon.
    @Query(
        "SELECT COALESCE(MAX(beaconSequence), 0) + 1 FROM track_points " +
            "WHERE beaconActivityId = :activityId",
    )
    suspend fun getNextBeaconSequence(activityId: Long): Long

    // Adds a batch of breadcrumbs without replacing existing sequences.
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(points: List<TrackPointEntity>): List<Long>

    // Loads a delay-eligible batch of uploadable, visible points.
    @Query(
        "SELECT * FROM track_points WHERE beaconActivityId = :activityId AND hidden = 0 " +
            "AND uploadedAtMillis IS NULL AND recordedAtMillis <= :cutoffMillis " +
            "ORDER BY beaconSequence LIMIT :limit",
    )
    suspend fun getUploadBatch(activityId: Long, cutoffMillis: Long, limit: Int): List<TrackPointEntity>

    // Counts pending beacon points, including points held by the privacy delay.
    @Query("SELECT COUNT(*) FROM track_points WHERE beaconActivityId = :activityId AND hidden = 0 AND uploadedAtMillis IS NULL")
    suspend fun getPendingUploadCount(activityId: Long): Int

    // Marks an acknowledged beacon sequence batch as uploaded.
    @Query(
        "UPDATE track_points SET uploadedAtMillis = :uploadedAtMillis " +
            "WHERE beaconActivityId = :activityId AND beaconSequence IN (:sequences)",
    )
    suspend fun markUploaded(activityId: Long, sequences: List<Long>, uploadedAtMillis: Long)

    // Finds a public beacon point for photo pinning after the server confirms upload.
    @Query("SELECT * FROM track_points WHERE beaconActivityId = :activityId AND hidden = 0 " +
        "AND uploadedAtMillis IS NOT NULL ORDER BY uploadedAtMillis DESC LIMIT 1")
    suspend fun getLatestUploadedPoint(activityId: Long): TrackPointEntity?

    // Removes breadcrumbs belonging to an activity.
    @Query("DELETE FROM track_points WHERE activityId = :activityId")
    suspend fun deleteForActivity(activityId: Long)

    // Clears beacon upload associations without erasing the recorded activity route.
    @Query(
        "UPDATE track_points SET beaconActivityId = NULL, beaconSequence = NULL, uploadedAtMillis = NULL " +
            "WHERE beaconActivityId = :activityId",
    )
    suspend fun clearBeaconAssociation(activityId: Long)
}
