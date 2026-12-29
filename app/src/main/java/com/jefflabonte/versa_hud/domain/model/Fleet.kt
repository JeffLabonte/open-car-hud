package com.jefflabonte.versa_hud.domain.model

import java.net.URI

data class FleetSettings(
    val enabled: Boolean = false,
    val serverUrl: String = "",
    val token: String = "",
    val manualVin: String = ""
) {
    val isConfigured: Boolean get() = serverUrl.isNotBlank() && token.isNotBlank()

    override fun toString(): String = "FleetSettings(enabled=$enabled, serverUrl=$serverUrl)"
}

/** Why fleet tracking is not fully working, for display to the driver. */
enum class FleetIssue {
    NO_VIN,
    LOCATION_UNAVAILABLE,
    UNAUTHORIZED,
    UNKNOWN_VEHICLE,
    REJECTED
}

/** One GPS reading from the phone. */
data class LocationFix(
    val timeMillis: Long,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float? = null,
    val altitudeMeters: Double? = null,
    val bearingDegrees: Float? = null,
    val speedKmh: Float? = null
)

private val VIN_PATTERN = Regex("[A-HJ-NPR-Z0-9]{11,17}")

/** Mirrors open-car-fleet's VIN validation so both sides match the same value. */
fun normaliseVin(raw: String): String? =
    raw.filterNot { it.isWhitespace() }.uppercase().takeIf { VIN_PATTERN.matches(it) }

/** Returns the URL without a trailing slash, or null unless it is a valid HTTPS URL. */
fun normaliseServerUrl(raw: String): String? {
    val trimmed = raw.trim().trimEnd('/')
    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
    return trimmed.takeIf { uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank() }
}
