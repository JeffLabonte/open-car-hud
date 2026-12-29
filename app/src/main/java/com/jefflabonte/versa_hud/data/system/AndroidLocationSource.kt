package com.jefflabonte.versa_hud.data.system

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.PowerManager
import com.jefflabonte.versa_hud.domain.model.LocationFix
import com.jefflabonte.versa_hud.domain.system.LocationSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import javax.inject.Inject

class AndroidLocationSource @Inject constructor(
    @param:ApplicationContext private val context: Context
) : LocationSource {

    private val locationManager = context.getSystemService(LocationManager::class.java)

    override fun isAvailable(): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED &&
            locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)

    // A missing permission throws SecurityException, which LocationSource documents.
    @SuppressLint("MissingPermission")
    override fun locations(): Flow<LocationFix> = callbackFlow {
        // Every method is overridden: API 26-29 do not provide default implementations.
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                trySend(location.toFix())
            }

            override fun onProviderEnabled(provider: String) = Unit

            override fun onProviderDisabled(provider: String) = Unit

            @Deprecated("Required before API 29")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }
        // Keeps fixes flowing while the screen is off.
        val wakeLock = context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "versahud:trip-location")

        locationManager.requestLocationUpdates(
            LocationManager.GPS_PROVIDER,
            INTERVAL_MS,
            0f,
            listener,
            Looper.getMainLooper()
        )
        wakeLock.acquire(MAX_WAKE_LOCK_MS)

        awaitClose {
            locationManager.removeUpdates(listener)
            if (wakeLock.isHeld) wakeLock.release()
        }
    }

    private fun Location.toFix() = LocationFix(
        timeMillis = time,
        latitude = latitude,
        longitude = longitude,
        accuracyMeters = if (hasAccuracy()) accuracy else null,
        altitudeMeters = if (hasAltitude()) altitude else null,
        bearingDegrees = if (hasBearing()) bearing else null,
        speedKmh = if (hasSpeed()) speed * KMH_PER_METER_PER_SECOND else null
    )

    private companion object {
        const val INTERVAL_MS = 1_000L
        const val MAX_WAKE_LOCK_MS = 12 * 60 * 60 * 1000L
        const val KMH_PER_METER_PER_SECOND = 3.6f
    }
}
