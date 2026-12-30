package com.jefflabonte.versa_hud.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.jefflabonte.versa_hud.FleetTestResult
import com.jefflabonte.versa_hud.FleetUiState
import com.jefflabonte.versa_hud.R
import com.jefflabonte.versa_hud.domain.model.FleetIssue
import com.jefflabonte.versa_hud.domain.model.FleetSettings
import com.jefflabonte.versa_hud.domain.model.normaliseServerUrl
import com.jefflabonte.versa_hud.domain.model.normaliseVin
import com.jefflabonte.versa_hud.domain.model.parseFleetSetupQrPayload
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

/** Compact entry point for fleet tracking; the form opens in a dialog. */
@Composable
fun FleetSettingsSection(
    state: FleetUiState,
    testResult: FleetTestResult?,
    onSave: (FleetSettings) -> Unit,
    onLocationDenied: (FleetSettings) -> Unit,
    onTestConnection: (FleetSettings) -> Unit,
    onClearTestResult: () -> Unit
) {
    var showDialog by rememberSaveable { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.fleet_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = stringResource(statusText(state)),
                style = MaterialTheme.typography.bodySmall,
                color = if (state.issue == null) {
                    MaterialTheme.colorScheme.onBackground
                } else {
                    MaterialTheme.colorScheme.error
                },
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        TextButton(onClick = { showDialog = true }) {
            Text(stringResource(R.string.fleet_configure))
        }
    }

    if (showDialog) {
        FleetSettingsDialog(
            initial = state.settings,
            testResult = testResult,
            onSave = onSave,
            onLocationDenied = onLocationDenied,
            onTestConnection = onTestConnection,
            onDismiss = {
                showDialog = false
                onClearTestResult()
            }
        )
    }
}

@Composable
private fun FleetSettingsDialog(
    initial: FleetSettings,
    testResult: FleetTestResult?,
    onSave: (FleetSettings) -> Unit,
    onLocationDenied: (FleetSettings) -> Unit,
    onTestConnection: (FleetSettings) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var enabled by remember(initial) { mutableStateOf(initial.enabled) }
    var serverUrl by remember(initial) { mutableStateOf(initial.serverUrl) }
    var token by remember(initial) { mutableStateOf(initial.token) }
    var manualVin by remember(initial) { mutableStateOf(initial.manualVin) }
    var scanMessage by rememberSaveable { mutableStateOf<String?>(null) }
    val scanner = remember(context) { GmsBarcodeScanning.getClient(context) }

    val normalisedUrl = normaliseServerUrl(serverUrl)
    val urlValid = normalisedUrl != null || serverUrl.isBlank()
    val vinValid = manualVin.isBlank() || normaliseVin(manualVin) != null
    val configured = normalisedUrl != null && token.isNotBlank()
    val canSave = urlValid && vinValid && (!enabled || configured)

    fun edited() = FleetSettings(
        enabled = enabled,
        serverUrl = normalisedUrl.orEmpty(),
        token = token.trim(),
        manualVin = normaliseVin(manualVin).orEmpty()
    )

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
            onSave(edited())
        } else {
            onLocationDenied(edited())
        }
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.fleet_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.fleet_enable),
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
                Text(
                    text = stringResource(R.string.fleet_privacy_notice),
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = { Text(stringResource(R.string.fleet_server_url)) },
                    isError = !urlValid,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    supportingText = { Text(stringResource(R.string.fleet_server_url_help)) }
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text(stringResource(R.string.fleet_token)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                TextButton(
                    onClick = {
                        scanMessage = null
                        scanner.startScan()
                            .addOnSuccessListener { barcode ->
                                val scanned = barcode.rawValue?.let(::parseFleetSetupQrPayload)
                                if (scanned == null) {
                                    scanMessage = context.getString(R.string.fleet_qr_invalid)
                                } else {
                                    enabled = true
                                    serverUrl = scanned.serverUrl
                                    token = scanned.token
                                    scanMessage = context.getString(R.string.fleet_qr_loaded)
                                }
                            }
                            .addOnFailureListener {
                                scanMessage = context.getString(R.string.fleet_qr_failed)
                            }
                    }
                ) {
                    Text(stringResource(R.string.fleet_scan_qr))
                }
                scanMessage?.let {
                    Text(
                        text = it,
                        color = if (it == context.getString(R.string.fleet_qr_loaded)) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        }
                    )
                }
                OutlinedTextField(
                    value = manualVin,
                    onValueChange = { manualVin = it },
                    label = { Text(stringResource(R.string.fleet_vin)) },
                    isError = !vinValid,
                    singleLine = true,
                    supportingText = { Text(stringResource(R.string.fleet_vin_help)) }
                )
                TextButton(
                    onClick = { onTestConnection(edited()) },
                    enabled = configured && testResult != FleetTestResult.TESTING
                ) {
                    Text(stringResource(R.string.fleet_test))
                }
                testResult?.let {
                    Text(
                        text = stringResource(testText(it)),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave,
                onClick = {
                    val missingLocation = context.checkSelfPermission(
                        Manifest.permission.ACCESS_FINE_LOCATION
                    ) != PackageManager.PERMISSION_GRANTED
                    if (enabled && missingLocation) {
                        permissionLauncher.launch(fleetPermissions())
                    } else {
                        onSave(edited())
                        onDismiss()
                    }
                }
            ) {
                Text(stringResource(R.string.fleet_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

private fun fleetPermissions(): Array<String> {
    val location = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION
    )
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        location + Manifest.permission.POST_NOTIFICATIONS
    } else {
        location
    }
}

private fun statusText(state: FleetUiState): Int = when (state.issue) {
    FleetIssue.NO_VIN -> R.string.fleet_issue_no_vin
    FleetIssue.LOCATION_UNAVAILABLE -> R.string.fleet_issue_location
    FleetIssue.UNAUTHORIZED -> R.string.fleet_issue_unauthorized
    FleetIssue.UNKNOWN_VEHICLE -> R.string.fleet_issue_unknown_vehicle
    FleetIssue.REJECTED -> R.string.fleet_issue_rejected
    null -> if (state.settings.enabled) R.string.fleet_on else R.string.fleet_off
}

private fun testText(result: FleetTestResult): Int = when (result) {
    FleetTestResult.TESTING -> R.string.fleet_test_running
    FleetTestResult.SUCCESS -> R.string.fleet_test_success
    FleetTestResult.NO_VIN -> R.string.fleet_issue_no_vin
    FleetTestResult.UNAUTHORIZED -> R.string.fleet_issue_unauthorized
    FleetTestResult.UNKNOWN_VEHICLE -> R.string.fleet_issue_unknown_vehicle
    FleetTestResult.FAILED -> R.string.fleet_test_failed
}
