package com.jefflabonte.versa_hud.domain.repository

import android.bluetooth.BluetoothDevice
import com.jefflabonte.versa_hud.domain.model.ObdCommandReadiness
import com.jefflabonte.versa_hud.domain.model.ObdMetrics
import kotlinx.coroutines.flow.StateFlow

interface ObdRepository {
    val metricsFlow: StateFlow<ObdMetrics?>
    suspend fun connect(device: BluetoothDevice): Result<String>
    suspend fun checkReadiness(): ObdCommandReadiness
    fun startMonitoring(intervalMs: Long = 2000)
    fun stopMonitoring()
    fun isConnected(): Boolean
    fun getAtzInfo(): String

    /** The vehicle's VIN, or null when not connected or the car does not report one. */
    suspend fun readVin(): String?

    /**
     * Cancels polling and closes the socket. Suspend-safe: blocking close
     * is dispatched to the IO dispatcher internally.
     */
    suspend fun close()
}
