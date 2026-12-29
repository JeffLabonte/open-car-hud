package com.jefflabonte.versa_hud.domain.system

import com.jefflabonte.versa_hud.domain.model.LocationFix
import kotlinx.coroutines.flow.Flow

interface LocationSource {
    /** False when the location permission is missing or GPS is turned off. */
    fun isAvailable(): Boolean

    /** GPS fixes while collected. Fails with [SecurityException] without permission. */
    fun locations(): Flow<LocationFix>
}
