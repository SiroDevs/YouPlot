package com.you.plot.core.database.daos

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.you.plot.core.database.model.TrackPointEntity

// Reads and writes ordered activity breadcrumbs and plan upload state.
@Dao
interface TrackPointDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(point: TrackPointEntity): Long

    @Query("SELECT COALESCE(MAX(sequence), 0) + 1 FROM track_points WHERE activityId = :activityId")
    suspend fun getNextSequence(activityId: Long): Long

    @Query("SELECT COALESCE(MAX(beaconSequence), 0) + 1 FROM track_points WHERE beaconPlanId = :planId")
    suspend fun getNextBeaconSequence(planId: Long): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(points: List<TrackPointEntity>): List<Long>

    // Loads delayed, visible points in upload order.
    @Query(
        "SELECT * FROM track_points WHERE beaconPlanId = :planId AND hidden = 0 " +
            "AND uploadedAtMillis IS NULL AND recordedAtMillis <= :cutoffMillis " +
            "ORDER BY beaconSequence LIMIT :limit",
    )
    suspend fun getUploadBatch(planId: Long, cutoffMillis: Long, limit: Int): List<TrackPointEntity>

    @Query("SELECT COUNT(*) FROM track_points WHERE beaconPlanId = :planId AND hidden = 0 AND uploadedAtMillis IS NULL")
    suspend fun getPendingUploadCount(planId: Long): Int

    @Query(
        "SELECT MIN(recordedAtMillis) FROM track_points WHERE beaconPlanId = :planId " +
            "AND hidden = 0 AND uploadedAtMillis IS NULL",
    )
    // Finds the next point whose privacy delay has not expired.
    suspend fun getOldestPendingUploadRecordedAt(planId: Long): Long?

    @Query("UPDATE track_points SET uploadedAtMillis = :uploadedAtMillis " +
        "WHERE beaconPlanId = :planId AND beaconSequence IN (:sequences)")
    suspend fun markUploaded(planId: Long, sequences: List<Long>, uploadedAtMillis: Long)

    @Query(
        "SELECT p.* FROM track_points p INNER JOIN activitys a ON a.id = :activityId " +
            "WHERE p.beaconPlanId = a.planId AND p.hidden = 0 AND p.uploadedAtMillis IS NOT NULL " +
            "ORDER BY p.uploadedAtMillis DESC LIMIT 1",
    )
    suspend fun getLatestUploadedPoint(activityId: Long): TrackPointEntity?

    @Query("DELETE FROM track_points WHERE activityId = :activityId")
    suspend fun deleteForActivity(activityId: Long)

    // Clears only beacon metadata, preserving each activity route.
    @Query("UPDATE track_points SET beaconActivityId = NULL, beaconPlanId = NULL, " +
        "beaconSequence = NULL, uploadedAtMillis = NULL WHERE beaconPlanId = :planId")
    suspend fun clearBeaconAssociation(planId: Long)

    @Query("UPDATE track_points SET beaconActivityId = NULL, beaconPlanId = NULL, " +
        "beaconSequence = NULL, uploadedAtMillis = NULL")
    suspend fun clearAllBeaconAssociations()
}
