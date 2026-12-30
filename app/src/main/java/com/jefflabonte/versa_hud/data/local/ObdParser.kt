package com.jefflabonte.versa_hud.data.local

import com.jefflabonte.versa_hud.domain.model.normaliseVin

/**
 * Utility object for parsing raw ELM327/OBD-II PID responses into typed values.
 */
object ObdParser {

    private fun cleanResponse(response: String): String {
        return response
            .replace(Regex("[\\s>]"), "")
            .uppercase()
    }

    fun parseSpeedValue(response: String): Int? {
        return parsePayload(response, "410D", 1)?.first()?.toInt()
    }

    fun parseRpmValue(response: String): Int? {
        val payload = parsePayload(response, "410C", 2) ?: return null
        return (payload[0] * 256 + payload[1]) / 4
    }

    fun parseFuelLevelValue(response: String): Float? {
        val payload = parsePayload(response, "412F", 1) ?: return null
        return payload.first() * 100f / 255f
    }

    fun parseCoolantTemperatureValue(response: String): Int? {
        val payload = parsePayload(response, "4105", 1) ?: return null
        return payload.first() - 40
    }

    fun parseFuelRateValue(response: String): Double? {
        val payload = parsePayload(response, "415E", 2) ?: return null
        return (256.0 * payload[0] + payload[1]) / 20.0
    }

    fun parseEngineTemperatureValue(response: String): Int? =
        parsePayload(response, "415C", 1)?.first()?.minus(40)

    fun parseEngineLoadValue(response: String): Float? =
        parsePayload(response, "4104", 1)?.first()?.times(100f / 255f)

    fun parseIntakeAirTemperatureValue(response: String): Int? =
        parsePayload(response, "410F", 1)?.first()?.minus(40)

    fun parseThrottlePositionValue(response: String): Float? =
        parsePayload(response, "4111", 1)?.first()?.times(100f / 255f)

    fun parseControlModuleVoltageValue(response: String): Double? {
        val payload = parsePayload(response, "4142", 2) ?: return null
        return (payload[0] * 256.0 + payload[1]) / 1000.0
    }

    /**
     * Parses Mode 01 PID 01 monitor status. The high bit is the MIL and the
     * lower seven bits are the number of stored DTCs.
     */
    fun parseWarningStatusValue(response: String): Pair<Boolean, Int>? {
        val status = parsePayload(response, "4101", 4)?.first() ?: return null
        return (status and 0x80 != 0) to (status and 0x7F)
    }

    /** Parses Mode 03 DTCs, omitting the all-zero terminator. */
    fun parseDiagnosticTroubleCodes(response: String): List<String>? {
        val clean = cleanResponse(response)
        val markerIndex = clean.indexOf("43")
        if (markerIndex < 0) return null
        val payload = clean.substring(markerIndex + 2)
        if (payload.length < 4 || payload.any { it !in HEX_DIGITS }) return null
        return payload.chunked(4).mapNotNull { bytes ->
            if (bytes == "0000") return@mapNotNull null
            val first = bytes.substring(0, 2).toInt(16)
            val prefix = "PCBU"[first shr 6]
            "$prefix${(first shr 4) and 0x03}${first and 0x0F}${bytes.substring(2)}"
        }
    }

    /**
     * Parses a Mode 09 PID 02 reply, either CAN multi-frame (`0:4902…`, `1:…`) or
     * legacy protocols (several `4902NN` lines).
     */
    fun parseVinValue(response: String): String? {
        val lines = response.split('\r', '\n').map(::cleanResponse).filter { it.isNotEmpty() }
        val frames = lines.filter { FRAME_PREFIX.containsMatchIn(it) }
        val data = if (frames.isNotEmpty()) {
            val joined = frames.joinToString("") { it.substringAfter(':') }
            // Skip the "4902" marker and the data item count.
            joined.substringAfter("4902", "").drop(2)
        } else {
            lines.filter { it.startsWith("4902") }.joinToString("") { it.drop(6) }
        }

        val vin = data.chunked(2)
            .map { it.toIntOrNull(16) ?: return null }
            .filter { it != 0 }
            .take(VIN_LENGTH)
            .map { it.toChar() }
            .joinToString("")
        return normaliseVin(vin)?.takeIf { it.length == VIN_LENGTH }
    }

    private fun parsePayload(response: String, marker: String, byteCount: Int): List<Int>? {
        val clean = cleanResponse(response)
        val markerIndex = clean.indexOf(marker)
        if (markerIndex < 0) return null

        val payloadStart = markerIndex + marker.length
        val payloadEnd = payloadStart + byteCount * 2
        if (payloadEnd > clean.length) return null

        val payload = clean.substring(payloadStart, payloadEnd)
        if (payload.any { it !in HEX_DIGITS }) return null

        return payload.chunked(2).map { it.toInt(16) }
    }

    private const val HEX_DIGITS = "0123456789ABCDEF"
    private const val VIN_LENGTH = 17
    private val FRAME_PREFIX = Regex("^[0-9A-F]:")
}
