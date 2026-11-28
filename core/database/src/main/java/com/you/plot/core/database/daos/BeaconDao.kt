package com.you.plot.core.database.daos

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.you.plot.core.database.model.BeaconDashboardRow
import com.you.plot.core.database.model.BeaconEntity
import kotlinx.coroutines.flow.Flow

// Reads and writes one beacon record per plan.
@Dao
interface BeaconDao {
    // Observes each beacon with its latest plan activity for dashboard history.
    @Query(
        "SELECT b.planId AS planId, latest.id AS activityId, p.routeId AS routeId, " +
            "latest.status AS activityStatus, latest.startedAt AS startedAtMillis, " +
            "b.status AS beaconStatus, b.createdAtMillis AS createdAtMillis, " +
            "b.expiresAtMillis AS expiresAtMillis, b.shareUrl AS shareUrl FROM beacons b " +
            "INNER JOIN plans p ON p.id = b.planId " +
            "INNER JOIN activitys latest ON latest.id = (SELECT candidate.id FROM activitys candidate " +
            "WHERE candidate.planId = b.planId ORDER BY COALESCE(candidate.startedAt, 0) DESC, " +
            "candidate.id DESC LIMIT 1) ORDER BY b.updatedAtMillis DESC",
    )
    fun observeDashboardRows(): Flow<List<BeaconDashboardRow>>

    // Looks up a plan beacon through one of its activities.
    @Query("SELECT b.* FROM beacons b INNER JOIN activitys a ON a.planId = b.planId WHERE a.id = :activityId")
    suspend fun getByActivityId(activityId: Long): BeaconEntity?

    @Query("SELECT * FROM beacons WHERE planId = :planId")
    suspend fun getByPlanId(planId: Long): BeaconEntity?

    @Query("SELECT planId FROM activitys WHERE id = :activityId")
    suspend fun getPlanIdForActivity(activityId: Long): Long?

    // Observes the plan beacon for the tracking screen.
    @Query("SELECT b.* FROM beacons b INNER JOIN activitys a ON a.planId = b.planId WHERE a.id = :activityId")
    fun observeByActivityId(activityId: Long): Flow<BeaconEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(beacon: BeaconEntity)

    @Query("UPDATE beacons SET lastUploadedSequence = MAX(lastUploadedSequence, :sequence), " +
        "nextSequence = MAX(nextSequence, :sequence + 1), updatedAtMillis = :updatedAtMillis WHERE planId = :planId")
    suspend fun markUploaded(planId: Long, sequence: Long, updatedAtMillis: Long)

    @Query("UPDATE beacons SET status = 'ended', updatedAtMillis = :updatedAtMillis WHERE planId = :planId")
    suspend fun markEnded(planId: Long, updatedAtMillis: Long)

    @Update
    suspend fun update(beacon: BeaconEntity)

    @Query("DELETE FROM beacons WHERE planId = :planId")
    suspend fun deleteForPlan(planId: Long)

    @Query("DELETE FROM beacons")
    suspend fun deleteAll()

    @Query("SELECT nextSequence FROM beacons WHERE planId = :planId")
    suspend fun getNextSequence(planId: Long): Long?

    @Query("UPDATE beacons SET nextSequence = :sequence + 1 WHERE planId = :planId")
    suspend fun advanceSequence(planId: Long, sequence: Long)

    @Query("UPDATE beacons SET nextSequence = MAX(nextSequence, :sequence + 1), " +
        "lastUploadedSequence = MAX(lastUploadedSequence, :sequence) WHERE planId = :planId")
    suspend fun recoverSequence(planId: Long, sequence: Long)
}
