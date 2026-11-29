package com.afa.gold.broker

import org.junit.Assert.*
import org.junit.Test

class BrokerConnectionProfileTest {
    @Test fun acceptsSingleCustomerActivationCode() {
        val profile = BrokerConnectionProfile.parse("afa1-abcde-12345-fghij-67890")
        assertEquals("AFA1-ABCDE-12345-FGHIJ-67890", profile.activationCode)
        assertFalse(profile.safeDescription().contains(profile.activationCode))
    }

    @Test fun trimsWhitespaceAndLineBreaks() {
        val profile = BrokerConnectionProfile.parse("  AFA1-ABCDE-12345-FGHIJ-67890\n")
        assertEquals("AFA1-ABCDE-12345-FGHIJ-67890", profile.activationCode)
    }

    @Test fun rejectsIncompleteOrMalformedCodes() {
        listOf(
            "",
            "AFA-MT5|1|https://bridge.example.com|token|XAUUSD",
            "AFA1-ABCDE-12345",
            "AFA1-ABCDE-12345-FGHIJ-6789!",
            "OTHER-ABCDE-12345-FGHIJ-67890"
        ).forEach { value ->
            assertTrue("Should reject: $value", runCatching {
                BrokerConnectionProfile.parse(value)
            }.isFailure)
        }
    }
}
