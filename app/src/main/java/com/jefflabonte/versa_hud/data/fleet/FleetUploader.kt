package com.jefflabonte.versa_hud.data.fleet

import com.jefflabonte.versa_hud.data.local.FleetDao
import com.jefflabonte.versa_hud.data.local.FleetTripEntity
import com.jefflabonte.versa_hud.domain.model.FleetIssue
import com.jefflabonte.versa_hud.domain.repository.FleetSettingsRepository
import kotlinx.coroutines.flow.first
import java.io.IOException
import javax.inject.Inject

/** Sends queued trips to open-car-fleet and removes what the server acknowledged. */
class FleetUploader @Inject constructor(
    private val dao: FleetDao,
    private val api: FleetApi,
    private val settingsRepository: FleetSettingsRepository
) {
    private enum class TripResult { DONE, SKIP, RETRY, STOP }

    /** Returns false when the upload should be retried later. */
    suspend fun upload(): Boolean {
        val settings = settingsRepository.settings.first()
        if (!settings.enabled || !settings.isConfigured) return true
        if (settingsRepository.issue.first() == FleetIssue.UNAUTHORIZED) return true
        dao.trimPoints(MAX_QUEUED_POINTS)

        val credentials = FleetCredentials(settings.serverUrl, settings.token)
        return try {
            for (trip in dao.trips()) {
                when (uploadTrip(credentials, trip)) {
                    TripResult.RETRY -> return false
                    TripResult.STOP -> return true
                    TripResult.DONE, TripResult.SKIP -> Unit
                }
            }
            true
        } catch (_: IOException) {
            false
        }
    }

    private suspend fun uploadTrip(
        credentials: FleetCredentials,
        trip: FleetTripEntity
    ): TripResult {
        val tripResponse = api.putTrip(credentials, trip)
        if (!tripResponse.isSuccess) return handleError(tripResponse, trip)

        while (true) {
            val points = dao.points(trip.clientTripId, BATCH_SIZE)
            if (points.isEmpty()) break
            val response = api.postPoints(credentials, trip.clientTripId, points)
            if (response.status == UNPROCESSABLE) {
                settingsRepository.setIssue(FleetIssue.REJECTED)
            } else if (!response.isSuccess) {
                return handleError(response, trip)
            }
            dao.deletePoints(points)
        }

        // The snapshot was already final, so the server has everything about this trip.
        if (trip.endedAt != null) dao.deleteTrip(trip.clientTripId)
        if (settingsRepository.issue.first() == FleetIssue.UNKNOWN_VEHICLE) {
            settingsRepository.setIssue(null)
        }
        return TripResult.DONE
    }

    private suspend fun handleError(response: ApiResponse, trip: FleetTripEntity): TripResult =
        when {
            response.status == UNAUTHORIZED || response.status == FORBIDDEN -> {
                settingsRepository.setIssue(FleetIssue.UNAUTHORIZED)
                TripResult.STOP
            }
            response.status == NOT_FOUND && response.errorCode == "vin_not_found" -> {
                settingsRepository.setIssue(FleetIssue.UNKNOWN_VEHICLE)
                TripResult.SKIP
            }
            response.status == CONFLICT || response.status == UNPROCESSABLE -> {
                settingsRepository.setIssue(FleetIssue.REJECTED)
                dao.deletePoints(trip.clientTripId)
                dao.deleteTrip(trip.clientTripId)
                TripResult.SKIP
            }
            else -> TripResult.RETRY
        }

    private companion object {
        const val BATCH_SIZE = 500
        const val MAX_QUEUED_POINTS = 50_000
        const val UNAUTHORIZED = 401
        const val FORBIDDEN = 403
        const val NOT_FOUND = 404
        const val CONFLICT = 409
        const val UNPROCESSABLE = 422
    }
}
