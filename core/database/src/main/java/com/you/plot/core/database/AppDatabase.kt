package com.you.plot.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.you.plot.core.database.daos.PlanDao
import com.you.plot.core.database.daos.EventDao
import com.you.plot.core.database.daos.ListingDao
import com.you.plot.core.database.daos.RouteDao
import com.you.plot.core.database.daos.ActivityDao
import com.you.plot.core.database.daos.BeaconDao
import com.you.plot.core.database.daos.StartPointDao
import com.you.plot.core.database.daos.TrackPointDao
import com.you.plot.core.database.daos.WaypointDao
import com.you.plot.core.database.model.ListingEntity
import com.you.plot.core.database.model.ListingItemEntity
import com.you.plot.core.database.model.PlanEntity
import com.you.plot.core.database.model.EventEntity
import com.you.plot.core.database.model.RouteEntity
import com.you.plot.core.database.model.ActivityEntity
import com.you.plot.core.database.model.BeaconEntity
import com.you.plot.core.database.model.StartPointEntity
import com.you.plot.core.database.model.TrackPointEntity
import com.you.plot.core.database.model.WaypointEntity

@Database(
    entities = [
        ActivityEntity::class,
        EventEntity::class,
        ListingEntity::class,
        ListingItemEntity::class,
        PlanEntity::class,
        RouteEntity::class,
        StartPointEntity::class,
        TrackPointEntity::class,
        BeaconEntity::class,
        WaypointEntity::class,
    ],
    version = 8,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun activityDao(): ActivityDao
    // Returns local beacon state access.
    abstract fun beaconDao(): BeaconDao
    abstract fun eventDao(): EventDao
    abstract fun listingDao(): ListingDao
    abstract fun planDao(): PlanDao
    abstract fun routeDao(): RouteDao
    abstract fun startPointDao(): StartPointDao
    // Returns local track point access.
    abstract fun trackPointDao(): TrackPointDao
    abstract fun waypointDao(): WaypointDao

    companion object {
        const val DATABASE_NAME = "youplot.db"
        const val DATABASE_VERSION = 8
        val MIGRATION_7_8 = DatabaseMigrations.MIGRATION_7_8

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                val migrationTime = System.currentTimeMillis()
                database.execSQL(
                    "ALTER TABLE activitys ADD COLUMN pausedDurationMs INTEGER NOT NULL DEFAULT 0",
                )
                database.execSQL("ALTER TABLE activitys ADD COLUMN pausedAt INTEGER")
                database.execSQL("ALTER TABLE activitys ADD COLUMN pendingStopWaypointId INTEGER")
                database.execSQL("ALTER TABLE activitys ADD COLUMN activeStopWaypointId INTEGER")
                database.execSQL("ALTER TABLE activitys ADD COLUMN lastStopReminderWaypointId INTEGER")
                database.execSQL(
                    """UPDATE activitys
                        SET pausedDurationMs = MAX(0, ? - startedAt - elapsedTime * 1000),
                            pausedAt = CASE WHEN status = 'PAUSED' THEN ? ELSE NULL END
                        WHERE startedAt IS NOT NULL""",
                    arrayOf(migrationTime, migrationTime),
                )
            }
        }

        // Adds local breadcrumb and beacon state tables without changing existing rows.
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """CREATE TABLE IF NOT EXISTS track_points (
                        activityId INTEGER NOT NULL,
                        sequence INTEGER NOT NULL,
                        recordedAtMillis INTEGER NOT NULL,
                        latitude REAL NOT NULL,
                        longitude REAL NOT NULL,
                        accuracyMeters REAL,
                        speedMetersPerSecond REAL,
                        bearingDegrees REAL,
                        altitudeMeters REAL,
                        batteryPercent INTEGER,
                        uploadedAtMillis INTEGER,
                        PRIMARY KEY(activityId, sequence),
                        FOREIGN KEY(activityId) REFERENCES activitys(id)
                            ON UPDATE NO ACTION ON DELETE CASCADE
                    )""",
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_track_points_activityId_recordedAtMillis " +
                        "ON track_points(activityId, recordedAtMillis)",
                )
                database.execSQL(
                    """CREATE TABLE IF NOT EXISTS beacons (
                        activityId INTEGER NOT NULL,
                        remoteId TEXT NOT NULL,
                        status TEXT NOT NULL,
                        createdAtMillis INTEGER NOT NULL,
                        expiresAtMillis INTEGER NOT NULL,
                        updatedAtMillis INTEGER NOT NULL,
                        lastUploadedSequence INTEGER NOT NULL,
                        showSpeed INTEGER NOT NULL,
                        delaySeconds INTEGER NOT NULL,
                        PRIMARY KEY(activityId),
                        FOREIGN KEY(activityId) REFERENCES activitys(id)
                            ON UPDATE NO ACTION ON DELETE CASCADE
                    )""",
                )
            }
        }

        // Adds beacon-specific upload sequences and a local privacy exclusion flag.
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE track_points ADD COLUMN beaconActivityId INTEGER")
                database.execSQL("ALTER TABLE track_points ADD COLUMN beaconSequence INTEGER")
                database.execSQL(
                    "ALTER TABLE track_points ADD COLUMN hidden INTEGER NOT NULL DEFAULT 0",
                )
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS " +
                        "index_track_points_beaconActivityId_beaconSequence " +
                        "ON track_points(beaconActivityId, beaconSequence)",
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS " +
                        "index_track_points_beaconActivityId_hidden_uploadedAtMillis_recordedAtMillis " +
                        "ON track_points(beaconActivityId, hidden, uploadedAtMillis, recordedAtMillis)",
                )
            }
        }

        // Adds opt-in privacy-zone settings to saved start points.
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE start_points ADD COLUMN isPrivate INTEGER NOT NULL DEFAULT 0")
                database.execSQL("ALTER TABLE start_points ADD COLUMN privacyRadiusM INTEGER NOT NULL DEFAULT 500")
            }
        }

        // Adds the selected chat access mode without changing existing beacon records.
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE beacons ADD COLUMN chatMode TEXT NOT NULL DEFAULT 'viewers'")
            }
        }

        // Adds local gallery visibility without changing existing beacons.
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE beacons ADD COLUMN galleryEnabled INTEGER NOT NULL DEFAULT 1")
            }
        }
    }
}
