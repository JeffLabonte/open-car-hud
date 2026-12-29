package com.jefflabonte.versa_hud.data.repository

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.jefflabonte.versa_hud.data.system.TokenCipher
import com.jefflabonte.versa_hud.domain.model.FleetIssue
import com.jefflabonte.versa_hud.domain.model.FleetSettings
import com.jefflabonte.versa_hud.domain.repository.FleetSettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DataStoreFleetSettingsRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val tokenCipher: TokenCipher
) : FleetSettingsRepository {

    private val enabled = booleanPreferencesKey("fleet_enabled")
    private val serverUrl = stringPreferencesKey("fleet_server_url")
    private val encryptedToken = stringPreferencesKey("fleet_token_encrypted")
    private val manualVin = stringPreferencesKey("fleet_manual_vin")
    private val issueName = stringPreferencesKey("fleet_issue")

    override val settings: Flow<FleetSettings> = context.dataStore.data
        .map { preferences ->
            FleetSettings(
                enabled = preferences[enabled] ?: false,
                serverUrl = preferences[serverUrl].orEmpty(),
                token = preferences[encryptedToken]?.let(tokenCipher::decrypt).orEmpty(),
                manualVin = preferences[manualVin].orEmpty()
            )
        }
        .distinctUntilChanged()

    override val issue: Flow<FleetIssue?> = context.dataStore.data
        .map { preferences -> FleetIssue.entries.find { it.name == preferences[issueName] } }
        .distinctUntilChanged()

    override suspend fun save(settings: FleetSettings) {
        context.dataStore.edit { preferences ->
            preferences[enabled] = settings.enabled
            preferences[serverUrl] = settings.serverUrl
            preferences[encryptedToken] = tokenCipher.encrypt(settings.token)
            preferences[manualVin] = settings.manualVin
            preferences.remove(issueName)
        }
    }

    override suspend fun setIssue(issue: FleetIssue?) {
        context.dataStore.edit { preferences ->
            if (issue == null) {
                preferences.remove(issueName)
            } else {
                preferences[issueName] = issue.name
            }
        }
    }
}
