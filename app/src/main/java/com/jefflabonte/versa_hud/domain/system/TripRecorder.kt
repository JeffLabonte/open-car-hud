package com.jefflabonte.versa_hud.domain.system

import com.jefflabonte.versa_hud.domain.model.TripData
import kotlinx.coroutines.Deferred

/** Records the movement of the current trip for fleet tracking. */
interface TripRecorder {
    fun start(startTimeMillis: Long)

    /** Ends the recording. Resolves to the GPS distance, or null if nothing was recorded. */
    fun finish(trip: TripData): Deferred<Double?>
}
