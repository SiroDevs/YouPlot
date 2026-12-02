package com.you.plot.app

import androidx.room.testing.MigrationTestHelper
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.you.plot.core.common.entity.SportType
import com.you.plot.core.database.AppDatabase
import com.you.plot.core.database.model.ActivityEntity
import com.you.plot.core.database.model.BeaconEntity
import com.you.plot.core.database.model.PlanEntity
import com.you.plot.core.database.model.RouteEntity
import com.you.plot.core.database.model.TrackPointEntity
import androidx.sqlite.db.SupportSQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first

// Verifies the beacon migrations preserve existing version-one user data.
@RunWith(AndroidJUnit4::class)
class BeaconDatabaseMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
    )

    // Applies every migration from the original schema and checks saved records remain.
    @Test
    fun versionOneDataSurvivesBeaconMigrations() {
        val versionOne = helper.createDatabase(TEST_DATABASE_NAME, 1)
        versionOne.execSQL(
            """INSERT INTO routes (
                id, name, description, sportType, startLat, startLng, endLat, endLng,
                waypoints, elevationPoints, totalDist, elevationGain, elevationLoss,
                isRoundTrip, createdAt, polyline, isFavorite, deletedAt
            ) VALUES (1, 'Saved route', '', 'RUNNING', 1, 2, 3, 4, '[]', '[]', 10, 0, 0, 0, 1, '', 0, NULL)""",
        )
        versionOne.execSQL(
            """INSERT INTO plans (
                id, routeId, name, description, sportType, startDate, numberOfDays,
                avgSpeed, avgDailyDist, createdAt, isFavorite, deletedAt
            ) VALUES (1, 1, 'Saved plan', '', 'RUNNING', 1, 1, 5, 10, 1, 0, NULL)""",
        )
        versionOne.execSQL(
            """INSERT INTO start_points (
                id, name, latitude, longitude, countryCode, usageCount, lastUsedAt,
                createdAt, isFavorite, deletedAt
            ) VALUES (1, 'Saved home', 1, 2, 'KE', 0, NULL, 1, 0, NULL)""",
        )
        versionOne.close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DATABASE_NAME,
            AppDatabase.DATABASE_VERSION,
            true,
            AppDatabase.MIGRATION_1_2,
            AppDatabase.MIGRATION_2_3,
            AppDatabase.MIGRATION_3_4,
            AppDatabase.MIGRATION_4_5,
            AppDatabase.MIGRATION_5_6,
            AppDatabase.MIGRATION_6_7,
            AppDatabase.MIGRATION_7_8,
        )

        assertEquals(1L, countRows(migrated, "routes"))
        assertEquals(1L, countRows(migrated, "plans"))
        assertEquals(1L, countRows(migrated, "start_points"))
        migrated.close()
    }

    // Verifies live sequences, cutoff filtering, the 50-point cap, and pending count.
    @Test
    fun livePointSequencesRespectCutoffAndBatchLimit() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        val routeId = database.routeDao().insertRoute(
            RouteEntity(
                name = "Test route",
                description = "",
                sportType = SportType.RUNNING,
                startLat = 0.0,
                startLng = 0.0,
                endLat = 0.0,
                endLng = 0.0,
                waypoints = "[]",
                elevationPoints = "[]",
                totalDist = 0.0,
                elevationGain = 0.0,
                elevationLoss = 0.0,
                isRoundTrip = false,
                createdAt = 1L,
            ),
        )
        val planId = database.planDao().insertPlan(
            PlanEntity(
                routeId = routeId,
                name = "Test plan",
                description = "",
                startDate = 1L,
                numberOfDays = 1,
                avgSpeed = 0.0,
                avgDailyDist = 0.0,
                createdAt = 1L,
            ),
        )
        val activityId = database.activityDao().insertActivity(
            ActivityEntity(
                planId = planId,
                routeId = routeId,
                status = "IN_PROGRESS",
                startedAt = 1L,
                elapsedTime = 0L,
                currentLat = null,
                currentLng = null,
                currentSpeed = 0.0,
                distCovered = 0.0,
                waypointProgress = "[]",
                estimatedCompletion = null,
            ),
        )
        database.beaconDao().upsert(
            BeaconEntity(
                planId = planId,
                clientRef = "plan:$planId",
                ownerUserId = "owner-id",
                remoteId = "remote",
                slug = "test-slug",
                shareUrl = "https://example.test/b/test-slug",
                status = "live",
                createdAtMillis = 1L,
                expiresAtMillis = 100_000L,
                updatedAtMillis = 1L,
                lastUploadedSequence = 0L,
                nextSequence = 1L,
                showSpeed = true,
                delaySeconds = 60,
                chatMode = "members",
            ),
        )
        val dashboardRows = database.beaconDao().observeDashboardRows().first()
        assertEquals(1, dashboardRows.size)
        assertEquals(activityId, dashboardRows.single().activityId)
        assertEquals(planId, dashboardRows.single().planId)
        assertEquals(routeId, dashboardRows.single().routeId)
        assertEquals("IN_PROGRESS", dashboardRows.single().activityStatus)
        assertEquals("live", dashboardRows.single().beaconStatus)

        val trackPointDao = database.trackPointDao()
        for (expectedSequence in 1L..51L) {
            val assignedSequence = trackPointDao.getNextBeaconSequence(planId)
            assertEquals(expectedSequence, assignedSequence)
            trackPointDao.insert(uploadPoint(activityId, planId, assignedSequence, expectedSequence * 1_000L))
        }

        assertEquals(0, trackPointDao.getUploadBatch(planId, 999L, 50).size)
        assertEquals(1, trackPointDao.getUploadBatch(planId, 1_000L, 1).size)
        assertEquals(50, trackPointDao.getUploadBatch(planId, Long.MAX_VALUE, 50).size)
        assertEquals(51, trackPointDao.getPendingUploadCount(planId))
        assertEquals(1_000L, trackPointDao.getOldestPendingUploadRecordedAt(planId))
        trackPointDao.clearBeaconAssociation(planId)
        assertEquals(0, trackPointDao.getPendingUploadCount(planId))
        assertEquals(51, countActivityPoints(database, activityId))
        assertEquals(1L, trackPointDao.getNextBeaconSequence(planId))

        database.close()
    }

    // Builds an uploadable point with a chosen live sequence and recorded time.
    private fun uploadPoint(activityId: Long, planId: Long, beaconSequence: Long, recordedAt: Long) =
        TrackPointEntity(
            activityId = activityId,
            sequence = beaconSequence,
            beaconPlanId = planId,
            beaconSequence = beaconSequence,
            recordedAtMillis = recordedAt,
            latitude = 0.0,
            longitude = 0.0,
            accuracyMeters = null,
            speedMetersPerSecond = null,
            bearingDegrees = null,
            altitudeMeters = null,
            batteryPercent = null,
        )

    // Counts rows in a preserved legacy table.
    private fun countRows(database: SupportSQLiteDatabase, table: String): Long =
        database.query("SELECT COUNT(*) FROM $table").use { cursor ->
            cursor.moveToFirst()
            cursor.getLong(0)
        }

    // Confirms deleting beacon state keeps the owner's activity breadcrumb history.
    private fun countActivityPoints(database: AppDatabase, activityId: Long): Int =
        database.openHelper.readableDatabase
            .query("SELECT COUNT(*) FROM track_points WHERE activityId = $activityId")
            .use { cursor -> cursor.moveToFirst(); cursor.getInt(0) }

    private companion object {
        const val TEST_DATABASE_NAME = "beacon-migration-test"
    }
}
