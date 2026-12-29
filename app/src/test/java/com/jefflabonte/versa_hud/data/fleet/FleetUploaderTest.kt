package com.jefflabonte.versa_hud.data.fleet

import com.jefflabonte.versa_hud.data.local.FleetPointEntity
import com.jefflabonte.versa_hud.data.local.FleetTripEntity
import com.jefflabonte.versa_hud.domain.model.FleetIssue
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.IOException

class FleetUploaderTest {

    private val dao = FakeFleetDao()
    private val api: FleetApi = mockk()
    private val settings = FakeFleetSettingsRepository()
    private val uploader = FleetUploader(dao, api, settings)

    private val trip = FleetTripEntity(
        clientTripId = "trip-1",
        vin = "1HGCM82633A004352",
        startedAt = 0L,
        endedAt = 60_000L
    )

    @BeforeEach
    fun setUp() {
        dao.trips[trip.clientTripId] = trip
        repeat(501) { seq ->
            dao.points.add(FleetPointEntity(trip.clientTripId, seq, seq * 2000L, 45.0, -73.0))
        }
        coEvery { api.putTrip(any(), any()) } returns ApiResponse(200)
        coEvery { api.postPoints(any(), any(), any()) } returns ApiResponse(200)
    }

    @Test
    fun `uploads a finished trip in batches and removes it`() = runTest {
        assertTrue(uploader.upload())

        coVerify(exactly = 2) { api.postPoints(any(), trip.clientTripId, any()) }
        assertTrue(dao.points.isEmpty())
        assertTrue(dao.trips.isEmpty())
    }

    @Test
    fun `keeps an open trip after uploading its points`() = runTest {
        dao.trips[trip.clientTripId] = trip.copy(endedAt = null)

        assertTrue(uploader.upload())

        assertTrue(dao.points.isEmpty())
        assertEquals(1, dao.trips.size)
    }

    @Test
    fun `keeps the queue and retries after a network or server error`() = runTest {
        coEvery { api.putTrip(any(), any()) } throws IOException()
        assertFalse(uploader.upload())

        coEvery { api.putTrip(any(), any()) } returns ApiResponse(503)
        assertFalse(uploader.upload())

        assertEquals(501, dao.points.size)
    }

    @Test
    fun `stops calling the server once the token is refused`() = runTest {
        coEvery { api.putTrip(any(), any()) } returns ApiResponse(401)

        assertTrue(uploader.upload())
        assertTrue(uploader.upload())

        coVerify(exactly = 1) { api.putTrip(any(), any()) }
        assertEquals(FleetIssue.UNAUTHORIZED, settings.issue.value)
        assertEquals(501, dao.points.size)
    }

    @Test
    fun `keeps a trip whose VIN the server does not know`() = runTest {
        coEvery { api.putTrip(any(), any()) } returns
            ApiResponse(404, """{"error":{"code":"vin_not_found","message":"Unknown"}}""")

        assertTrue(uploader.upload())

        assertEquals(FleetIssue.UNKNOWN_VEHICLE, settings.issue.value)
        assertEquals(1, dao.trips.size)
    }

    @Test
    fun `discards a trip the server rejects as conflicting`() = runTest {
        coEvery { api.putTrip(any(), any()) } returns ApiResponse(409)

        assertTrue(uploader.upload())

        assertEquals(FleetIssue.REJECTED, settings.issue.value)
        assertTrue(dao.trips.isEmpty())
        assertTrue(dao.points.isEmpty())
    }
}
