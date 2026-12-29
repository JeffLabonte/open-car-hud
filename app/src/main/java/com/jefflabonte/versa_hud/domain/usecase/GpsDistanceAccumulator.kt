package com.jefflabonte.versa_hud.domain.usecase

import com.jefflabonte.versa_hud.domain.model.LocationFix
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Sums the distance between GPS fixes, ignoring noise. */
class GpsDistanceAccumulator {
    var distanceKm = 0.0
        private set

    private var anchor: LocationFix? = null

    fun add(fix: LocationFix) {
        val accuracy = fix.accuracyMeters ?: 0f
        if (accuracy > MAX_ACCURACY_METERS) return
        val previous = anchor
        if (previous == null) {
            anchor = fix
            return
        }
        val seconds = (fix.timeMillis - previous.timeMillis) / 1000.0
        if (seconds <= 0) return
        val meters = haversineMeters(previous, fix)
        // Jitter while parked: keep the anchor so slow movement still adds up.
        val stationary = fix.speedKmh?.let { it < STATIONARY_SPEED_KMH } == true
        if (stationary || meters < max(MIN_STEP_METERS, accuracy.toDouble())) return
        if (meters / seconds > MAX_SPEED_METERS_PER_SECOND) return
        distanceKm += meters / 1000.0
        anchor = fix
    }

    private fun haversineMeters(from: LocationFix, to: LocationFix): Double {
        val latitudeDelta = Math.toRadians(to.latitude - from.latitude)
        val longitudeDelta = Math.toRadians(to.longitude - from.longitude)
        val a = sin(latitudeDelta / 2).pow(2) +
            cos(Math.toRadians(from.latitude)) * cos(Math.toRadians(to.latitude)) *
            sin(longitudeDelta / 2).pow(2)
        return 2 * EARTH_RADIUS_METERS * asin(sqrt(a))
    }

    private companion object {
        const val EARTH_RADIUS_METERS = 6_371_000.0
        const val MAX_ACCURACY_METERS = 30f
        const val MIN_STEP_METERS = 8.0
        const val STATIONARY_SPEED_KMH = 1f
        const val MAX_SPEED_METERS_PER_SECOND = 70.0
    }
}
