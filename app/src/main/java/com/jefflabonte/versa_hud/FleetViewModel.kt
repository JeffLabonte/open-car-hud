package com.jefflabonte.versa_hud

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jefflabonte.versa_hud.data.fleet.FleetApi
import com.jefflabonte.versa_hud.data.fleet.FleetCredentials
import com.jefflabonte.versa_hud.data.fleet.UploadScheduler
import com.jefflabonte.versa_hud.domain.model.FleetIssue
import com.jefflabonte.versa_hud.domain.model.FleetSettings
import com.jefflabonte.versa_hud.domain.model.normaliseVin
import com.jefflabonte.versa_hud.domain.repository.FleetSettingsRepository
import com.jefflabonte.versa_hud.domain.repository.ObdRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

data class FleetUiState(
    val settings: FleetSettings = FleetSettings(),
    val issue: FleetIssue? = null
)

enum class FleetTestResult {
    TESTING,
    SUCCESS,
    NO_VIN,
    UNAUTHORIZED,
    UNKNOWN_VEHICLE,
    FAILED
}

@HiltViewModel
class FleetViewModel @Inject constructor(
    private val settingsRepository: FleetSettingsRepository,
    private val obdRepository: ObdRepository,
    private val api: FleetApi,
    private val uploadScheduler: UploadScheduler
) : ViewModel() {

    val uiState: StateFlow<FleetUiState> =
        combine(settingsRepository.settings, settingsRepository.issue, ::FleetUiState)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), FleetUiState())

    private val _testResult = MutableStateFlow<FleetTestResult?>(null)
    val testResult: StateFlow<FleetTestResult?> = _testResult.asStateFlow()
    private var testJob: Job? = null

    fun save(settings: FleetSettings) {
        viewModelScope.launch {
            settingsRepository.save(settings)
            uploadScheduler.schedule(tripFinished = true)
        }
    }

    /** Tracking cannot work without the location permission, so it stays off. */
    fun onLocationDenied(settings: FleetSettings) {
        viewModelScope.launch {
            settingsRepository.save(settings.copy(enabled = false))
            settingsRepository.setIssue(FleetIssue.LOCATION_UNAVAILABLE)
        }
    }

    fun testConnection(settings: FleetSettings) {
        testJob?.cancel()
        testJob = viewModelScope.launch {
            _testResult.value = FleetTestResult.TESTING
            val vin = obdRepository.readVin() ?: normaliseVin(settings.manualVin)
            _testResult.value = if (vin == null) {
                FleetTestResult.NO_VIN
            } else {
                checkVehicle(FleetCredentials(settings.serverUrl, settings.token), vin)
            }
        }
    }

    fun clearTestResult() {
        testJob?.cancel()
        _testResult.value = null
    }

    private suspend fun checkVehicle(
        credentials: FleetCredentials,
        vin: String
    ): FleetTestResult = try {
        val response = api.getVehicle(credentials, vin)
        when {
            response.isSuccess -> FleetTestResult.SUCCESS
            response.status == 401 || response.status == 403 -> FleetTestResult.UNAUTHORIZED
            response.errorCode == "vin_not_found" -> FleetTestResult.UNKNOWN_VEHICLE
            else -> FleetTestResult.FAILED
        }
    } catch (_: IOException) {
        FleetTestResult.FAILED
    }
}
