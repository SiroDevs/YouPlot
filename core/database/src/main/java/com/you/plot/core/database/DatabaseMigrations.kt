package com.you.plot.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object DatabaseMigrations {
    val MIGRATION_7_8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            addPlanPointAssociation(db)
            migrateBeaconRows(db)
            addPlanPointIndexes(db)
        }
    }

    private fun addPlanPointAssociation(database: SupportSQLiteDatabase) {
        database.execSQL("ALTER TABLE track_points ADD COLUMN beaconPlanId INTEGER")
        val associations = mutableListOf<PlanPointAssociation>()
        database.query(
            "SELECT p.activityId, p.sequence, a.planId FROM track_points p " +
                "INNER JOIN activitys a ON a.id = p.activityId " +
                "WHERE p.beaconActivityId IS NOT NULL " +
                "ORDER BY a.planId, p.recordedAtMillis, p.activityId, p.beaconSequence, p.sequence",
        ).use { cursor ->
            var currentPlanId = Long.MIN_VALUE
            var nextSequence = 1L
            while (cursor.moveToNext()) {
                val planId = cursor.getLong(2)
                if (planId != currentPlanId) {
                    currentPlanId = planId
                    nextSequence = 1L
                }
                associations += PlanPointAssociation(cursor.getLong(0), cursor.getLong(1), planId, nextSequence)
                nextSequence += 1L
            }
        }
        associations.forEach { point ->
            database.execSQL(
                "UPDATE track_points SET beaconPlanId = ?, beaconSequence = ?, beaconActivityId = NULL " +
                    "WHERE activityId = ? AND sequence = ?",
                arrayOf(point.planId, point.sequence, point.activityId, point.activitySequence),
            )
        }
    }

    private fun migrateBeaconRows(database: SupportSQLiteDatabase) {
        database.execSQL(
            """CREATE TABLE beacons_v8 (
                planId INTEGER NOT NULL PRIMARY KEY,
                clientRef TEXT NOT NULL DEFAULT '',
                ownerUserId TEXT NOT NULL DEFAULT '',
                remoteId TEXT NOT NULL,
                slug TEXT NOT NULL,
                shareUrl TEXT NOT NULL,
                status TEXT NOT NULL,
                createdAtMillis INTEGER NOT NULL,
                expiresAtMillis INTEGER NOT NULL,
                updatedAtMillis INTEGER NOT NULL,
                lastUploadedSequence INTEGER NOT NULL,
                nextSequence INTEGER NOT NULL DEFAULT 1,
                showSpeed INTEGER NOT NULL,
                delaySeconds INTEGER NOT NULL,
                chatMode TEXT NOT NULL DEFAULT 'members',
                galleryEnabled INTEGER NOT NULL DEFAULT 1,
                FOREIGN KEY(planId) REFERENCES plans(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )""",
        )
        database.execSQL(
            """INSERT INTO beacons_v8 (
                planId, clientRef, ownerUserId, remoteId, slug, shareUrl, status,
                createdAtMillis, expiresAtMillis, updatedAtMillis, lastUploadedSequence,
                nextSequence, showSpeed, delaySeconds, chatMode, galleryEnabled
            )
            SELECT a.planId, 'plan:' || a.planId, '', b.remoteId, '', '', 'ended',
                b.createdAtMillis, b.expiresAtMillis, b.updatedAtMillis,
                COALESCE((SELECT MAX(p.beaconSequence) FROM track_points p
                    WHERE p.beaconPlanId = a.planId AND p.uploadedAtMillis IS NOT NULL), 0),
                COALESCE((SELECT MAX(p.beaconSequence) + 1 FROM track_points p
                    WHERE p.beaconPlanId = a.planId), 1),
                b.showSpeed, b.delaySeconds,
                CASE WHEN b.chatMode = 'viewers' THEN 'members' ELSE b.chatMode END,
                1
            FROM beacons b INNER JOIN activitys a ON a.id = b.activityId
            WHERE b.activityId = (SELECT candidate.activityId FROM beacons candidate
                INNER JOIN activitys candidate_activity ON candidate_activity.id = candidate.activityId
                WHERE candidate_activity.planId = a.planId
                ORDER BY candidate.updatedAtMillis DESC, candidate.activityId DESC LIMIT 1)""",
        )
        database.execSQL("DROP TABLE beacons")
        database.execSQL("ALTER TABLE beacons_v8 RENAME TO beacons")
        database.execSQL("CREATE UNIQUE INDEX index_beacons_clientRef ON beacons(clientRef)")
    }

    private fun addPlanPointIndexes(database: SupportSQLiteDatabase) {
        database.execSQL(
            "CREATE UNIQUE INDEX index_track_points_beaconPlanId_beaconSequence " +
                "ON track_points(beaconPlanId, beaconSequence)",
        )
        database.execSQL(
            "CREATE INDEX index_track_points_beaconPlanId_hidden_uploadedAtMillis_recordedAtMillis " +
                "ON track_points(beaconPlanId, hidden, uploadedAtMillis, recordedAtMillis)",
        )
    }
}

private data class PlanPointAssociation(
    val activityId: Long,
    val activitySequence: Long,
    val planId: Long,
    val sequence: Long,
)
