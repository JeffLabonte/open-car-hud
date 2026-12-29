package com.jefflabonte.versa_hud.data.fleet

import com.jefflabonte.versa_hud.domain.model.FleetIssue
import com.jefflabonte.versa_hud.domain.model.LocationFix
import com.jefflabonte.versa_hud.domain.model.ObdMetrics
import com.jefflabonte.versa_hud.domain.model.TripData
import com.jefflabonte.versa_hud.domain.repository.ObdRepository
import com.jefflabonte.versa_hud.domain.system.LocationSource
import com.jefflabonte.versa_hud.domain.system.TimeProvider
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FleetTripRecorderTest {

    private val dao = FakeFleetDao()
    private val settings = FakeFleetSettingsRepository()
    private val fixes = MutableSharedFlow<LocationFix>()
    private val obdRepository: ObdRepository = mockk {
        coEvery { readVin() } returns "1HGCM82633A004352"
        every { metricsFlow } returns MutableStateFlow(ObdMetrics(speed = 40))
    }
    private val locationSource: LocationSource = mockk {
        every { isAvailable() } returns true
        every { locations() } returns fixes
    }
    private val uploadScheduler: UploadScheduler = mockk(relaxed = true)
    private val endedTrip = TripData(distanceKm = 1.0, endTimeMillis = 60_000L)

    private fun TestScope.recorder() = FleetTripRecorder(
        dao,
        obdRepository,
        settings,
        locationSource,
        uploadScheduler,
        TimeProvider { 0L },
        backgroundScope
    )

    private fun fix(millis: Long, latitude: Double) =
        LocationFix(millis, latitude, -73.0, accuracyMeters = 5f, speedKmh = 40f)

    @Test
    fun `queues spaced points and completes the trip`() = runTest {
        val recorder = recorder()
        recorder.start(0L)
        runCurrent()

        fixes.emit(fix(0, 45.000))
        fixes.emit(fix(1_000, 45.0001))
        fixes.emit(fix(10_000, 45.001))
        runCurrent()
        val gpsDistance = recorder.finish(endedTrip).await()

        assertEquals(listOf(0, 1), dao.points.map { it.seq })
        assertEquals(40, dao.points.first().obdSpeedKmh)
        assertEquals(0.111, gpsDistance!!, 0.001)
        val trip = dao.trips.values.single()
        assertEquals("1HGCM82633A004352", trip.vin)
        assertEquals(60_000L, trip.endedAt)
        verify { uploadScheduler.schedule(tripFinished = true) }
    }

    @Test
    fun `discards a trip that never moved`() = runTest {
        val recorder = recorder()
        recorder.start(0L)
        runCurrent()

        assertNull(recorder.finish(TripData()).await())

        assertTrue(dao.trips.isEmpty())
    }

    @Test
    fun `records nothing without a VIN`() = runTest {
        coEvery { obdRepository.readVin() } returns null
        val recorder = recorder()

        recorder.start(0L)
        runCurrent()

        assertEquals(FleetIssue.NO_VIN, settings.issue.value)
        assertNull(recorder.finish(endedTrip).await())
        assertTrue(dao.trips.isEmpty())
    }

    @Test
    fun `records nothing while disabled`() = runTest {
        settings.settings.value = settings.settings.value.copy(enabled = false)
        val recorder = recorder()

        recorder.start(0L)
        runCurrent()

        assertNull(recorder.finish(endedTrip).await())
        assertTrue(dao.trips.isEmpty())
    }
}
