package com.jefflabonte.versa_hud.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomSchemaTest {

    @get:Rule
    val migrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java
    )

    @Test
    fun currentSchemaCanBeCreated() {
        migrationTestHelper.createDatabase(DATABASE_NAME, 1).use { database: SupportSQLiteDatabase ->
            database.query("SELECT COUNT(*) FROM trips").use { cursor ->
                check(cursor.moveToFirst())
            }
        }
    }

    @Test
    fun migratesFromVersion1KeepingTrips() {
        migrationTestHelper.createDatabase(DATABASE_NAME, 1).use { database ->
            database.execSQL(
                "INSERT INTO trips (distanceKm, fuelConsumedLiters) VALUES (12.5, 1.0)"
            )
        }

        migrationTestHelper.runMigrationsAndValidate(
            DATABASE_NAME,
            2,
            true,
            MIGRATION_1_2
        ).use { database ->
            database.query("SELECT gpsDistanceKm FROM trips").use { cursor ->
                check(cursor.moveToFirst() && cursor.isNull(0))
            }
        }
    }

    private companion object {
        // MigrationTestHelper deletes this database, so it must never be the app's own.
        const val DATABASE_NAME = "migration_test_db"
    }
}
