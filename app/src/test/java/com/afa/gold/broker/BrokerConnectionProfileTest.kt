package com.afa.gold.broker

import org.junit.Assert.*
import org.junit.Test

class BrokerConnectionProfileTest {
    private val token = "Abcdefghijklmnopqrstuvwxyz0123456789"

    @Test fun parsesOnePasteAlpariMt5BridgeProfile() {
        val profile = BrokerConnectionProfile.parse(
            "AFA-MT5|1|https://bridge.example.com:8443|$token|xauusd"
        )
        assertEquals("https://bridge.example.com:8443", profile.endpoint)
        assertEquals(token, profile.accessToken)
        assertEquals("XAUUSD", profile.symbol)
        assertFalse(profile.safeDescription().contains(token))
    }

    @Test fun rejectsHttpAndInsecureEndpoint() {
        assertTrue(runCatching {
            BrokerConnectionProfile.parse("AFA-MT5|1|http://bridge.example.com|$token|XAUUSD")
        }.isFailure)
    }

    @Test fun rejectsMalformedVersionAndMissingFields() {
        assertTrue(runCatching {
            BrokerConnectionProfile.parse("AFA-MT5|2|https://bridge.example.com|$token|XAUUSD")
        }.isFailure)
        assertTrue(runCatching {
            BrokerConnectionProfile.parse("AFA-MT5|1|https://bridge.example.com|$token")
        }.isFailure)
    }

    @Test fun rejectsWeakTokenAndInvalidSymbol() {
        assertTrue(runCatching {
            BrokerConnectionProfile.parse("AFA-MT5|1|https://bridge.example.com|short|XAUUSD")
        }.isFailure)
        assertTrue(runCatching {
            BrokerConnectionProfile.parse("AFA-MT5|1|https://bridge.example.com|$token|")
        }.isFailure)
    }

    @Test fun rejectsCredentialsEmbeddedInEndpoint() {
        assertTrue(runCatching {
            BrokerConnectionProfile.parse("AFA-MT5|1|https://user:pass@bridge.example.com|$token|XAUUSD")
        }.isFailure)
    }
}
