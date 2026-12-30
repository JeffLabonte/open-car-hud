package com.jefflabonte.versa_hud.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert

/** A trip waiting to be uploaded to open-car-fleet. */
@Entity(tableName = "fleet_trips")
data class FleetTripEntity(
    @PrimaryKey val clientTripId: String,
    val vin: String,
    val startedAt: Long,
    val endedAt: Long? = null,
    val lastPointAt: Long? = null,
    val obdDistanceKm: Double? = null,
    val gpsDistanceKm: Double? = null,
    val fuelConsumedLiters: Double? = null
)

@Entity(tableName = "fleet_points", primaryKeys = ["clientTripId", "seq"])
data class FleetPointEntity(
    val clientTripId: String,
    val seq: Int,
    val recordedAt: Long,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float? = null,
    val altitudeMeters: Double? = null,
    val bearingDegrees: Float? = null,
    val gpsSpeedKmh: Float? = null,
    val obdSpeedKmh: Int? = null,
    val rpm: Int? = null,
    val fuelLevelPercent: Float? = null,
    val coolantTempC: Int? = null,
    val fuelRateLph: Double? = null,
    val engineTempC: Int? = null,
    val engineLoadPercent: Float? = null,
    val intakeAirTempC: Int? = null,
    val throttlePositionPercent: Float? = null,
    val voltageV: Double? = null,
    val diagnosticTroubleCodesJson: String? = null,
    val warningLightOn: Boolean? = null,
    val storedDtcCount: Int? = null
)

@Dao
interface FleetDao {
    @Upsert
    suspend fun saveTrip(trip: FleetTripEntity)

    @Query("SELECT * FROM fleet_trips ORDER BY startedAt")
    suspend fun trips(): List<FleetTripEntity>

    /** Ends trips left open by a process that was killed while recording. */
    @Query(
        "UPDATE fleet_trips SET endedAt = COALESCE(lastPointAt, startedAt) " +
            "WHERE endedAt IS NULL"
    )
    suspend fun closeOpenTrips()

    @Query("DELETE FROM fleet_trips WHERE clientTripId = :clientTripId")
    suspend fun deleteTrip(clientTripId: String)

    @Query("DELETE FROM fleet_points WHERE clientTripId = :clientTripId")
    suspend fun deletePoints(clientTripId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPoint(point: FleetPointEntity)

    @Query("SELECT * FROM fleet_points WHERE clientTripId = :clientTripId ORDER BY seq LIMIT :limit")
    suspend fun points(clientTripId: String, limit: Int): List<FleetPointEntity>

    @Delete
    suspend fun deletePoints(points: List<FleetPointEntity>)

    @Query(
        "DELETE FROM fleet_points WHERE rowid IN " +
            "(SELECT rowid FROM fleet_points ORDER BY recordedAt DESC LIMIT -1 OFFSET :maxPoints)"
    )
    suspend fun trimPoints(maxPoints: Int)
}
