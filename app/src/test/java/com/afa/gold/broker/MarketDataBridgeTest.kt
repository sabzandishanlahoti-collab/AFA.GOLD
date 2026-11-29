package com.afa.gold.broker

import org.junit.Assert.assertTrue
import org.junit.Test

class ReadOnlyHttpQuoteBridgeTest {
    private companion object { const val TOKEN = "test-bridge-token-123456789012345" }
    @Test fun rejectsHttpRatherThanHttps() {
        val thrown = runCatching { ReadOnlyHttpQuoteBridge("http://127.0.0.1:8080", TOKEN) }.exceptionOrNull()
        assertTrue(thrown is IllegalArgumentException)
    }

    @Test fun acceptsHttpsConfiguration() {
        assertTrue(ReadOnlyHttpQuoteBridge("https://localhost:8443", TOKEN) is ReadOnlyHttpQuoteBridge)
    }

    @Test fun rejectsMalformedOrCredentialedBridgeUrls() {
        listOf("https:///missing-host", "https://user:pass@localhost", "https://localhost?q=x",
            "https://localhost#frag", "ftp://localhost").forEach { candidate ->
            assertTrue(candidate, runCatching { ReadOnlyHttpQuoteBridge(candidate, TOKEN) }.isFailure)
        }
    }

    @Test fun rejectsInvalidTimeoutsAndBlankSymbols() {
        assertTrue(runCatching { ReadOnlyHttpQuoteBridge("https://localhost", TOKEN, connectTimeoutMillis = 0) }.isFailure)
        assertTrue(runCatching { ReadOnlyHttpQuoteBridge("https://localhost", TOKEN, expectedSymbol = " ") }.isFailure)
    }

    @Test fun rejectsHeaderUnsafeOrOversizedBearerTokens() {
        listOf("short", "valid-token-with-newline-123456789\\n", "token with spaces 123456789012345",
            "x".repeat(257)).forEach { candidate ->
            assertTrue(runCatching { ReadOnlyHttpQuoteBridge("https://localhost", candidate) }.isFailure)
        }
    }
}
