package com.jefflabonte.versa_hud.data.fleet

import com.jefflabonte.versa_hud.data.local.FleetDao
import com.jefflabonte.versa_hud.data.local.FleetPointEntity
import com.jefflabonte.versa_hud.data.local.FleetTripEntity
import com.jefflabonte.versa_hud.domain.model.FleetIssue
import com.jefflabonte.versa_hud.domain.model.FleetSettings
import com.jefflabonte.versa_hud.domain.repository.FleetSettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow

class FakeFleetDao : FleetDao {
    val trips = mutableMapOf<String, FleetTripEntity>()
    val points = mutableListOf<FleetPointEntity>()

    override suspend fun saveTrip(trip: FleetTripEntity) {
        trips[trip.clientTripId] = trip
    }

    override suspend fun trips() = trips.values.sortedBy { it.startedAt }

    override suspend fun closeOpenTrips() {
        trips.replaceAll { _, trip ->
            if (trip.endedAt != null) trip
            else trip.copy(endedAt = trip.lastPointAt ?: trip.startedAt)
        }
    }

    override suspend fun deleteTrip(clientTripId: String) {
        trips.remove(clientTripId)
    }

    override suspend fun deletePoints(clientTripId: String) {
        points.removeAll { it.clientTripId == clientTripId }
    }

    override suspend fun insertPoint(point: FleetPointEntity) {
        points.add(point)
    }

    override suspend fun points(clientTripId: String, limit: Int) =
        points.filter { it.clientTripId == clientTripId }.sortedBy { it.seq }.take(limit)

    override suspend fun deletePoints(points: List<FleetPointEntity>) {
        this.points.removeAll(points.toSet())
    }

    override suspend fun trimPoints(maxPoints: Int) = Unit
}

class FakeFleetSettingsRepository : FleetSettingsRepository {
    override val settings = MutableStateFlow(
        FleetSettings(enabled = true, serverUrl = "https://fleet.example", token = "ocfd_test")
    )
    override val issue = MutableStateFlow<FleetIssue?>(null)

    override suspend fun save(settings: FleetSettings) {
        this.settings.value = settings
        issue.value = null
    }

    override suspend fun setIssue(issue: FleetIssue?) {
        this.issue.value = issue
    }
}
