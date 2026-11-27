package com.you.plot.core.database.daos

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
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

    // Assigns and inserts the next sequence without allowing concurrent gaps.
    @Transaction
    suspend fun insertNext(point: TrackPointEntity): Long {
        val sequence = getNextSequence(point.activityId)
        insert(point.copy(sequence = sequence))
        return sequence
    }

    // Adds a batch of breadcrumbs without replacing existing sequences.
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(points: List<TrackPointEntity>): List<Long>

    // Loads a bounded batch that has not been uploaded yet.
    @Query(
        "SELECT * FROM track_points WHERE activityId = :activityId " +
            "AND uploadedAtMillis IS NULL ORDER BY sequence LIMIT :limit"
    )
    suspend fun getPending(activityId: Long, limit: Int): List<TrackPointEntity>

    // Marks acknowledged breadcrumbs as uploaded.
    @Query(
        "UPDATE track_points SET uploadedAtMillis = :uploadedAtMillis " +
            "WHERE activityId = :activityId AND sequence IN (:sequences)"
    )
    suspend fun markUploaded(activityId: Long, sequences: List<Long>, uploadedAtMillis: Long)

    // Removes breadcrumbs belonging to an activity.
    @Query("DELETE FROM track_points WHERE activityId = :activityId")
    suspend fun deleteForActivity(activityId: Long)
}
