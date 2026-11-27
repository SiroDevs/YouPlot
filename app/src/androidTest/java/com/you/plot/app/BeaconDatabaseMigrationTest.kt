package com.you.plot.app

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.you.plot.core.database.AppDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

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
        )

        assertEquals(1L, countRows(migrated, "routes"))
        assertEquals(1L, countRows(migrated, "plans"))
        assertEquals(1L, countRows(migrated, "start_points"))
        migrated.close()
    }

    // Counts rows in a preserved legacy table.
    private fun countRows(database: SupportSQLiteDatabase, table: String): Long =
        database.query("SELECT COUNT(*) FROM $table").use { cursor ->
            cursor.moveToFirst()
            cursor.getLong(0)
        }

    private companion object {
        const val TEST_DATABASE_NAME = "beacon-migration-test"
    }
}
