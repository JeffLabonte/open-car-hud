package com.jefflabonte.versa_hud.domain.repository

import com.jefflabonte.versa_hud.domain.model.FleetIssue
import com.jefflabonte.versa_hud.domain.model.FleetSettings
import kotlinx.coroutines.flow.Flow

interface FleetSettingsRepository {
    val settings: Flow<FleetSettings>
    val issue: Flow<FleetIssue?>

    /** Persists the settings and clears any reported issue. */
    suspend fun save(settings: FleetSettings)

    suspend fun setIssue(issue: FleetIssue?)
}
