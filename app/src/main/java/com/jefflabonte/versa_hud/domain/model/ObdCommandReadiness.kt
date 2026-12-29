package com.jefflabonte.versa_hud.domain.model

data class ObdCommandReadiness(
    val commandAvailability: Map<String, Boolean>
) {
    val unavailableCommands: List<String>
        get() = commandAvailability.filterValues { !it }.keys.toList()

    val fuelRateAvailable: Boolean
        get() = commandAvailability["015E"] == true
}
