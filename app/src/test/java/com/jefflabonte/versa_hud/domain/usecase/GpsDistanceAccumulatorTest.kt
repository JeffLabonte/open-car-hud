package com.jefflabonte.versa_hud.domain.usecase

import com.jefflabonte.versa_hud.domain.model.LocationFix
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class GpsDistanceAccumulatorTest {

    private val accumulator = GpsDistanceAccumulator()

    /** 0.001 degrees of latitude is about 111 m. */
    private fun fix(
        seconds: Int,
        latitude: Double,
        accuracy: Float = 5f,
        speedKmh: Float? = 40f
    ) = LocationFix(
        timeMillis = seconds * 1000L,
        latitude = latitude,
        longitude = -73.0,
        accuracyMeters = accuracy,
        speedKmh = speedKmh
    )

    @Test
    fun `adds the distance between fixes`() {
        accumulator.add(fix(0, 45.000))
        accumulator.add(fix(10, 45.001))
        accumulator.add(fix(20, 45.002))

        assertEquals(0.222, accumulator.distanceKm, 0.001)
    }

    @Test
    fun `ignores inaccurate fixes, parked jitter and impossible jumps`() {
        accumulator.add(fix(0, 45.000))
        accumulator.add(fix(10, 45.001, accuracy = 100f))
        accumulator.add(fix(20, 45.001, speedKmh = 0f))
        accumulator.add(fix(30, 45.00001))
        accumulator.add(fix(31, 45.050))

        assertEquals(0.0, accumulator.distanceKm)
    }
}
