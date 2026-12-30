package com.jefflabonte.versa_hud.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.jefflabonte.versa_hud.domain.model.TripData

@Entity(tableName = "trips")
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val distanceKm: Double,
    val fuelConsumedLiters: Double,
    val coolantTempStartC: String?,
    val coolantTempCurrent: String?,
    val fuelLevelStart: Float?,
    val fuelLevelCurrent: Float?,
    val engineTemperatureCurrentC: Int?,
    val engineLoadCurrentPercent: Float?,
    val controlModuleVoltage: Double?,
    val diagnosticTroubleCodesJson: String?,
    val warningLightOn: Boolean?,
    val startTimeMillis: Long?,
    val endTimeMillis: Long?,
    val lastKnownTimestamp: Long?,
    val gpsDistanceKm: Double? = null
)

fun TripEntity.toDomain(): TripData = TripData(
    id = id,
    isInitialized = true,
    distanceKm = distanceKm,
    fuelConsumedLiters = fuelConsumedLiters,
    coolantTempStartC = coolantTempStartC,
    coolantTempCurrent = coolantTempCurrent,
    fuelLevelStart = fuelLevelStart,
    fuelLevelCurrent = fuelLevelCurrent,
    engineTemperatureCurrentC = engineTemperatureCurrentC,
    engineLoadCurrentPercent = engineLoadCurrentPercent,
    controlModuleVoltage = controlModuleVoltage,
    diagnosticTroubleCodes = diagnosticTroubleCodesJson?.let(::decodeDtcCodes),
    warningLightOn = warningLightOn,
    startTimeMillis = startTimeMillis,
    endTimeMillis = endTimeMillis,
    lastKnownTimestamp = lastKnownTimestamp,
    gpsDistanceKm = gpsDistanceKm
)

fun TripData.toEntity(): TripEntity = TripEntity(
    id = id,
    distanceKm = distanceKm,
    fuelConsumedLiters = fuelConsumedLiters,
    coolantTempStartC = coolantTempStartC,
    coolantTempCurrent = coolantTempCurrent,
    fuelLevelStart = fuelLevelStart,
    fuelLevelCurrent = fuelLevelCurrent,
    engineTemperatureCurrentC = engineTemperatureCurrentC,
    engineLoadCurrentPercent = engineLoadCurrentPercent,
    controlModuleVoltage = controlModuleVoltage,
    diagnosticTroubleCodesJson = diagnosticTroubleCodes?.let(::encodeDtcCodes),
    warningLightOn = warningLightOn,
    startTimeMillis = startTimeMillis,
    endTimeMillis = endTimeMillis,
    lastKnownTimestamp = lastKnownTimestamp,
    gpsDistanceKm = gpsDistanceKm
)

private fun encodeDtcCodes(codes: List<String>): String = codes.joinToString(",")

private fun decodeDtcCodes(value: String): List<String> =
    value.split(',').filter(String::isNotBlank)
