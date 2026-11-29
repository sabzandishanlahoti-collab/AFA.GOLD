package com.afa.gold.broker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadOnlyHttpQuoteBridgeTest {
    @Test fun rejectsHttpRatherThanHttps() {
        val thrown = runCatching { ReadOnlyHttpQuoteBridge("http://127.0.0.1:8080") }.exceptionOrNull()
        assertTrue(thrown is IllegalArgumentException)
    }

    @Test fun acceptsHttpsConfiguration() {
        val bridge = ReadOnlyHttpQuoteBridge("https://localhost:8443")
        assertTrue(bridge is ReadOnlyHttpQuoteBridge)
    }
}
