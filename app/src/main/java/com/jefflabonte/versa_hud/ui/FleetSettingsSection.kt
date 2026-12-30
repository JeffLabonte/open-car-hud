package com.jefflabonte.versa_hud.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Build
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.jefflabonte.versa_hud.FleetTestResult
import com.jefflabonte.versa_hud.FleetUiState
import com.jefflabonte.versa_hud.R
import com.jefflabonte.versa_hud.domain.model.FleetIssue
import com.jefflabonte.versa_hud.domain.model.FleetSettings
import com.jefflabonte.versa_hud.domain.model.normaliseServerUrl
import com.jefflabonte.versa_hud.domain.model.normaliseVin
import com.jefflabonte.versa_hud.domain.model.parseFleetSetupQrPayload
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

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
    var showScanner by rememberSaveable { mutableStateOf(false) }
    val cameraPermissionRequiredMessage =
        stringResource(R.string.fleet_camera_permission_required)
    val invalidQrMessage = stringResource(R.string.fleet_qr_invalid)
    val loadedQrMessage = stringResource(R.string.fleet_qr_loaded)
    val failedQrMessage = stringResource(R.string.fleet_qr_failed)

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
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showScanner = true
        } else {
            scanMessage = cameraPermissionRequiredMessage
        }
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
                        if (context.checkSelfPermission(Manifest.permission.CAMERA) ==
                            PackageManager.PERMISSION_GRANTED
                        ) {
                            showScanner = true
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    }
                ) {
                    Text(stringResource(R.string.fleet_scan_qr))
                }
                scanMessage?.let {
                    Text(
                        text = it,
                        color = if (it == loadedQrMessage) {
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

    if (showScanner) {
        QrScannerDialog(
            onRawValue = { rawValue ->
                val scanned = parseFleetSetupQrPayload(rawValue)
                if (scanned == null) {
                    scanMessage = invalidQrMessage
                    showScanner = false
                } else {
                    enabled = true
                    serverUrl = scanned.serverUrl
                    token = scanned.token
                    scanMessage = loadedQrMessage
                    showScanner = false
                }
            },
            onFailure = {
                scanMessage = failedQrMessage
                showScanner = false
            },
            onDismiss = { showScanner = false }
        )
    }
}

@Composable
private fun QrScannerDialog(
    onRawValue: (String) -> Unit,
    onFailure: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.fleet_scan_qr)) },
        text = {
            Box(modifier = Modifier.fillMaxWidth().height(300.dp)) {
                CameraPreview(onRawValue = onRawValue, onFailure = onFailure)
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
@SuppressLint("UnsafeOptInUsageError")
private fun CameraPreview(
    onRawValue: (String) -> Unit,
    onFailure: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }
    val scanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build()
        )
    }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val completed = remember { AtomicBoolean(false) }

    DisposableEffect(lifecycleOwner, scanner) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            runCatching {
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                    val mediaImage = imageProxy.image
                    if (mediaImage == null || completed.get()) {
                        imageProxy.close()
                        return@setAnalyzer
                    }
                    scanner.process(
                        InputImage.fromMediaImage(
                            mediaImage,
                            imageProxy.imageInfo.rotationDegrees
                        )
                    ).addOnSuccessListener { barcodes ->
                        barcodes.firstNotNullOfOrNull { it.rawValue }?.let { rawValue ->
                            if (completed.compareAndSet(false, true)) {
                                onRawValue(rawValue)
                            }
                        }
                    }.addOnFailureListener {
                        if (completed.compareAndSet(false, true)) onFailure()
                    }.addOnCompleteListener {
                        imageProxy.close()
                    }
                }
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis
                )
            }.onFailure {
                if (completed.compareAndSet(false, true)) onFailure()
            }
        }
        cameraProviderFuture.addListener(listener, ContextCompat.getMainExecutor(context))
        onDispose {
            completed.set(true)
            if (cameraProviderFuture.isDone) {
                runCatching { cameraProviderFuture.get().unbindAll() }
            }
            scanner.close()
            analysisExecutor.shutdown()
        }
    }
    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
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
