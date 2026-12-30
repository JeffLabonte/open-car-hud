package com.jefflabonte.versa_hud.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [TripEntity::class, FleetTripEntity::class, FleetPointEntity::class],
    version = 3,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun tripDao(): TripDao
    abstract fun fleetDao(): FleetDao
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE trips ADD COLUMN gpsDistanceKm REAL")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS fleet_trips (clientTripId TEXT NOT NULL, " +
                "vin TEXT NOT NULL, startedAt INTEGER NOT NULL, endedAt INTEGER, " +
                "lastPointAt INTEGER, obdDistanceKm REAL, gpsDistanceKm REAL, " +
                "fuelConsumedLiters REAL, PRIMARY KEY(clientTripId))"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS fleet_points (clientTripId TEXT NOT NULL, " +
                "seq INTEGER NOT NULL, recordedAt INTEGER NOT NULL, latitude REAL NOT NULL, " +
                "longitude REAL NOT NULL, accuracyMeters REAL, altitudeMeters REAL, " +
                "bearingDegrees REAL, gpsSpeedKmh REAL, obdSpeedKmh INTEGER, rpm INTEGER, " +
                "fuelLevelPercent REAL, coolantTempC INTEGER, fuelRateLph REAL, " +
                "PRIMARY KEY(clientTripId, seq))"
        )
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE trips ADD COLUMN engineTemperatureCurrentC INTEGER")
        db.execSQL("ALTER TABLE trips ADD COLUMN engineLoadCurrentPercent REAL")
        db.execSQL("ALTER TABLE trips ADD COLUMN controlModuleVoltage REAL")
        db.execSQL("ALTER TABLE trips ADD COLUMN diagnosticTroubleCodesJson TEXT")
        db.execSQL("ALTER TABLE trips ADD COLUMN warningLightOn INTEGER")
        db.execSQL("ALTER TABLE fleet_points ADD COLUMN engineTempC INTEGER")
        db.execSQL("ALTER TABLE fleet_points ADD COLUMN engineLoadPercent REAL")
        db.execSQL("ALTER TABLE fleet_points ADD COLUMN intakeAirTempC INTEGER")
        db.execSQL("ALTER TABLE fleet_points ADD COLUMN throttlePositionPercent REAL")
        db.execSQL("ALTER TABLE fleet_points ADD COLUMN voltageV REAL")
        db.execSQL("ALTER TABLE fleet_points ADD COLUMN diagnosticTroubleCodesJson TEXT")
        db.execSQL("ALTER TABLE fleet_points ADD COLUMN warningLightOn INTEGER")
        db.execSQL("ALTER TABLE fleet_points ADD COLUMN storedDtcCount INTEGER")
    }
}
