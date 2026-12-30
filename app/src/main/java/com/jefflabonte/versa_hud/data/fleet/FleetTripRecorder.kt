package com.jefflabonte.versa_hud.data.fleet

import com.jefflabonte.versa_hud.data.local.FleetDao
import com.jefflabonte.versa_hud.data.local.FleetPointEntity
import com.jefflabonte.versa_hud.data.local.FleetTripEntity
import com.jefflabonte.versa_hud.di.ApplicationScope
import com.jefflabonte.versa_hud.domain.model.FleetIssue
import com.jefflabonte.versa_hud.domain.model.LocationFix
import com.jefflabonte.versa_hud.domain.model.ObdMetrics
import com.jefflabonte.versa_hud.domain.model.TripData
import com.jefflabonte.versa_hud.domain.model.normaliseVin
import com.jefflabonte.versa_hud.domain.repository.FleetSettingsRepository
import com.jefflabonte.versa_hud.domain.repository.ObdRepository
import com.jefflabonte.versa_hud.domain.system.LocationSource
import com.jefflabonte.versa_hud.domain.system.TimeProvider
import com.jefflabonte.versa_hud.domain.system.TripRecorder
import com.jefflabonte.versa_hud.domain.usecase.GpsDistanceAccumulator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Queues the GPS track of the current trip for upload while fleet tracking is enabled.
 * [start] and [finish] must be called from the same thread.
 */
@Singleton
class FleetTripRecorder @Inject constructor(
    private val dao: FleetDao,
    private val obdRepository: ObdRepository,
    private val settingsRepository: FleetSettingsRepository,
    private val locationSource: LocationSource,
    private val uploadScheduler: UploadScheduler,
    private val timeProvider: TimeProvider,
    @ApplicationScope private val scope: CoroutineScope
) : TripRecorder {

    /** Mutated only by [job], and read by [finish] after joining it. */
    private class Session(val startTimeMillis: Long) {
        lateinit var job: Job
        var trip: FleetTripEntity? = null
        val distance = GpsDistanceAccumulator()
        var pointCount = 0
        var lastPointMillis: Long? = null
        var lastUploadMillis: Long? = null
    }

    private var session: Session? = null

    override fun start(startTimeMillis: Long) {
        if (session != null) return
        val started = Session(startTimeMillis)
        started.job = scope.launch {
            settingsRepository.settings
                .map { it.enabled to it.manualVin }
                .distinctUntilChanged()
                .collectLatest { (enabled, manualVin) ->
                    if (enabled) record(started, manualVin)
                }
        }
        session = started
    }

    override fun finish(trip: TripData): Deferred<Double?> {
        val finished = session ?: return CompletableDeferred(value = null)
        session = null
        return scope.async {
            finished.job.cancelAndJoin()
            val fleetTrip = finished.trip ?: return@async null
            val isEmpty = finished.pointCount == 0 &&
                trip.distanceKm <= 0.0 && trip.fuelConsumedLiters <= 0.0
            if (isEmpty) {
                dao.deleteTrip(fleetTrip.clientTripId)
                return@async null
            }
            val gpsDistanceKm = finished.distance.distanceKm.takeIf { finished.pointCount > 0 }
            dao.saveTrip(
                fleetTrip.copy(
                    endedAt = trip.endTimeMillis ?: timeProvider.nowMillis(),
                    obdDistanceKm = trip.distanceKm,
                    gpsDistanceKm = gpsDistanceKm,
                    fuelConsumedLiters = trip.fuelConsumedLiters
                )
            )
            uploadScheduler.schedule(tripFinished = true)
            gpsDistanceKm
        }
    }

    private suspend fun record(session: Session, manualVin: String) {
        val vin = session.trip?.vin ?: obdRepository.readVin() ?: normaliseVin(manualVin)
        if (vin == null) {
            settingsRepository.setIssue(FleetIssue.NO_VIN)
            return
        }
        if (!locationSource.isAvailable()) {
            settingsRepository.setIssue(FleetIssue.LOCATION_UNAVAILABLE)
            return
        }
        if (settingsRepository.issue.first() in CLEARED_ON_START) {
            settingsRepository.setIssue(null)
        }
        if (session.trip == null) {
            dao.closeOpenTrips()
            val trip = FleetTripEntity(
                clientTripId = UUID.randomUUID().toString(),
                vin = vin,
                startedAt = session.startTimeMillis
            )
            dao.saveTrip(trip)
            session.trip = trip
        }
        try {
            collectLocations(session)
        } catch (_: SecurityException) {
            settingsRepository.setIssue(FleetIssue.LOCATION_UNAVAILABLE)
        }
    }

    private suspend fun collectLocations(session: Session) = coroutineScope {
        // Metrics with the time they arrived, so old readings are not attached to new points.
        val latest = AtomicReference<Pair<ObdMetrics, Long>?>(null)
        val metricsJob = launch {
            obdRepository.metricsFlow.collect { metrics ->
                latest.set(metrics?.let { it to timeProvider.nowMillis() })
            }
        }
        locationSource.locations().collect { fix ->
            val metrics = latest.get()
                ?.takeIf { timeProvider.nowMillis() - it.second < METRICS_MAX_AGE_MS }
                ?.first
            addFix(session, fix, metrics)
        }
        metricsJob.cancel()
    }

    private suspend fun addFix(session: Session, fix: LocationFix, metrics: ObdMetrics?) {
        val trip = session.trip ?: return
        session.distance.add(fix)
        val lastPoint = session.lastPointMillis
        if (lastPoint != null && fix.timeMillis - lastPoint < POINT_INTERVAL_MS) return

        dao.insertPoint(
            FleetPointEntity(
                clientTripId = trip.clientTripId,
                seq = session.pointCount,
                recordedAt = fix.timeMillis,
                latitude = fix.latitude,
                longitude = fix.longitude,
                accuracyMeters = fix.accuracyMeters,
                altitudeMeters = fix.altitudeMeters,
                bearingDegrees = fix.bearingDegrees,
                gpsSpeedKmh = fix.speedKmh,
                obdSpeedKmh = metrics?.speed,
                rpm = metrics?.rpm,
                fuelLevelPercent = metrics?.fuelLevel,
                coolantTempC = metrics?.coolantTemperature,
                fuelRateLph = metrics?.fuelRate,
                engineTempC = metrics?.engineTemperature,
                engineLoadPercent = metrics?.engineLoadPercent,
                intakeAirTempC = metrics?.intakeAirTemperature,
                throttlePositionPercent = metrics?.throttlePositionPercent,
                voltageV = metrics?.controlModuleVoltage,
                diagnosticTroubleCodesJson = metrics?.diagnosticTroubleCodes
                    ?.joinToString(","),
                warningLightOn = metrics?.warningLightOn,
                storedDtcCount = metrics?.storedDtcCount
            )
        )
        session.pointCount++
        session.lastPointMillis = fix.timeMillis
        val updated = trip.copy(
            lastPointAt = fix.timeMillis,
            gpsDistanceKm = session.distance.distanceKm
        )
        dao.saveTrip(updated)
        session.trip = updated

        val lastUpload = session.lastUploadMillis
        if (lastUpload == null) {
            session.lastUploadMillis = fix.timeMillis
        } else if (fix.timeMillis - lastUpload >= UPLOAD_INTERVAL_MS) {
            session.lastUploadMillis = fix.timeMillis
            uploadScheduler.schedule(tripFinished = false)
        }
    }

    private companion object {
        const val POINT_INTERVAL_MS = 2_000L
        const val UPLOAD_INTERVAL_MS = 30_000L
        const val METRICS_MAX_AGE_MS = 5_000L
        val CLEARED_ON_START = setOf(
            FleetIssue.NO_VIN,
            FleetIssue.LOCATION_UNAVAILABLE,
            FleetIssue.REJECTED
        )
    }
}
