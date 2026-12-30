package com.jefflabonte.versa_hud.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class FleetSetupQrPayloadTest {
    @Test
    fun parsesValidSetupPayload() {
        val settings = parseFleetSetupQrPayload(
            """{"v":1,"server_url":"https://fleet.example.test","token":"ocfd_secret"}"""
        )

        assertEquals("https://fleet.example.test", settings?.serverUrl)
        assertEquals("ocfd_secret", settings?.token)
        assertEquals(true, settings?.enabled)
    }

    @Test
    fun rejectsInvalidSetupPayloads() {
        assertNull(parseFleetSetupQrPayload("""{"v":2,"server_url":"https://fleet.example.test","token":"ocfd_secret"}"""))
        assertNull(parseFleetSetupQrPayload("""{"v":1,"server_url":"http://fleet.example.test","token":"ocfd_secret"}"""))
        assertNull(parseFleetSetupQrPayload("""{"v":1,"server_url":"https://fleet.example.test","token":"bad"}"""))
    }
}
