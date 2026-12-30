package com.jefflabonte.versa_hud.data.fleet

import com.jefflabonte.versa_hud.data.local.FleetPointEntity
import com.jefflabonte.versa_hud.data.local.FleetTripEntity
import com.jefflabonte.versa_hud.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import javax.inject.Inject

data class ApiResponse(val status: Int, val body: String = "") {
    val isSuccess: Boolean get() = status in 200..299

    /** The `error.code` of an error reply, if the server sent one. */
    val errorCode: String?
        get() = runCatching { json.decodeFromString<ErrorBody>(body).error.code }.getOrNull()
}

data class FleetCredentials(val serverUrl: String, val token: String) {
    override fun toString(): String = "FleetCredentials(serverUrl=$serverUrl)"
}

/** open-car-fleet telemetry API v1 (see docs/fleet_telemetry.md). Calls throw [IOException]. */
interface FleetApi {
    suspend fun getVehicle(credentials: FleetCredentials, vin: String): ApiResponse
    suspend fun putTrip(credentials: FleetCredentials, trip: FleetTripEntity): ApiResponse
    suspend fun postPoints(
        credentials: FleetCredentials,
        clientTripId: String,
        points: List<FleetPointEntity>
    ): ApiResponse
}

class HttpFleetApi @Inject constructor(
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : FleetApi {

    override suspend fun getVehicle(credentials: FleetCredentials, vin: String) =
        send(credentials, "GET", "vehicles/$vin")

    override suspend fun putTrip(credentials: FleetCredentials, trip: FleetTripEntity) =
        send(credentials, "PUT", "trips/${trip.clientTripId}", encodeTrip(trip))

    override suspend fun postPoints(
        credentials: FleetCredentials,
        clientTripId: String,
        points: List<FleetPointEntity>
    ) = send(credentials, "POST", "trips/$clientTripId/points", encodePoints(points))

    private suspend fun send(
        credentials: FleetCredentials,
        method: String,
        path: String,
        body: String? = null
    ): ApiResponse = withContext(ioDispatcher) {
        val url = URL("${credentials.serverUrl}/api/v1/telemetry/$path")
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            // Never forward the token to a redirect target.
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Authorization", "Bearer ${credentials.token}")
            connection.setRequestProperty("Accept", "application/json")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            val status = connection.responseCode
            val stream = if (status < 400) connection.inputStream else connection.errorStream
            ApiResponse(status, stream?.bufferedReader()?.use { it.readText() }.orEmpty())
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 15_000
    }
}

private val json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

internal fun encodeTrip(trip: FleetTripEntity): String = json.encodeToString(
    TripBody(
        vin = trip.vin,
        startedAt = iso(trip.startedAt),
        endedAt = trip.endedAt?.let(::iso),
        obdDistanceKm = trip.obdDistanceKm,
        gpsDistanceKm = trip.gpsDistanceKm,
        fuelConsumedLiters = trip.fuelConsumedLiters
    )
)

internal fun encodePoints(points: List<FleetPointEntity>): String = json.encodeToString(
    PointsBody(
        points.map {
            PointBody(
                seq = it.seq,
                recordedAt = iso(it.recordedAt),
                latitude = it.latitude,
                longitude = it.longitude,
                accuracyMeters = it.accuracyMeters,
                altitudeMeters = it.altitudeMeters,
                bearingDegrees = it.bearingDegrees,
                gpsSpeedKmh = it.gpsSpeedKmh,
                obdSpeedKmh = it.obdSpeedKmh,
                rpm = it.rpm,
                fuelLevelPercent = it.fuelLevelPercent,
                coolantTempC = it.coolantTempC,
                fuelRateLph = it.fuelRateLph,
                engineTempC = it.engineTempC,
                engineLoadPercent = it.engineLoadPercent,
                intakeAirTempC = it.intakeAirTempC,
                throttlePositionPercent = it.throttlePositionPercent,
                batteryVoltageV = it.voltageV,
                diagnosticTroubleCodes = it.diagnosticTroubleCodesJson
                    ?.split(",")?.filter(String::isNotBlank),
                warningStatus = it.warningLightOn?.let { active ->
                    mapOf("check_engine" to active)
                },
                storedDtcCount = it.storedDtcCount
            )
        }
    )
)

private fun iso(epochMillis: Long): String = Instant.ofEpochMilli(epochMillis).toString()

@Serializable
private data class ErrorBody(val error: ErrorDetail)

@Serializable
private data class ErrorDetail(val code: String)

@Serializable
private data class TripBody(
    val vin: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("ended_at") val endedAt: String? = null,
    @SerialName("obd_distance_km") val obdDistanceKm: Double? = null,
    @SerialName("gps_distance_km") val gpsDistanceKm: Double? = null,
    @SerialName("fuel_consumed_l") val fuelConsumedLiters: Double? = null
)

@Serializable
private data class PointsBody(val points: List<PointBody>)

@Serializable
private data class PointBody(
    val seq: Int,
    @SerialName("recorded_at") val recordedAt: String,
    val latitude: Double,
    val longitude: Double,
    @SerialName("accuracy_m") val accuracyMeters: Float? = null,
    @SerialName("altitude_m") val altitudeMeters: Double? = null,
    @SerialName("bearing_deg") val bearingDegrees: Float? = null,
    @SerialName("gps_speed_kmh") val gpsSpeedKmh: Float? = null,
    @SerialName("obd_speed_kmh") val obdSpeedKmh: Int? = null,
    val rpm: Int? = null,
    @SerialName("fuel_level_pct") val fuelLevelPercent: Float? = null,
    @SerialName("coolant_temp_c") val coolantTempC: Int? = null,
    @SerialName("fuel_rate_lph") val fuelRateLph: Double? = null,
    @SerialName("engine_temp_c") val engineTempC: Int? = null,
    @SerialName("engine_load_pct") val engineLoadPercent: Float? = null,
    @SerialName("intake_air_temp_c") val intakeAirTempC: Int? = null,
    @SerialName("throttle_position_pct") val throttlePositionPercent: Float? = null,
    @SerialName("battery_voltage_v") val batteryVoltageV: Double? = null,
    @SerialName("diagnostic_trouble_codes") val diagnosticTroubleCodes: List<String>? = null,
    @SerialName("warning_status") val warningStatus: Map<String, Boolean>? = null,
    @SerialName("stored_dtc_count") val storedDtcCount: Int? = null
)
