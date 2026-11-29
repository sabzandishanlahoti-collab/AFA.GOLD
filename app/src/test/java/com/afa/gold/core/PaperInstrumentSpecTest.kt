package com.afa.gold.core

import java.math.BigDecimal
import org.junit.Assert.*
import org.junit.Test

class PaperInstrumentSpecTest {
    private val spec = PaperInstrumentSpec(
        symbol = "XAUUSD",
        contractMultiplier = BigDecimal("100"),
        volumeMinimum = BigDecimal("0.01"),
        volumeMaximum = BigDecimal("50"),
        volumeStep = BigDecimal("0.01"),
        tickSize = BigDecimal("0.01"),
        tickValuePerLot = BigDecimal("1"),
        quoteCurrency = "USD"
    )

    @Test fun acceptsBrokerAlignedVolumeWithinLimits() {
        assertTrue(spec.acceptsVolume(BigDecimal("0.01")))
        assertTrue(spec.acceptsVolume(BigDecimal("1.25")))
        assertTrue(spec.acceptsVolume(BigDecimal("50")))
    }

    @Test fun rejectsVolumeOutsideLimitsOrOffStep() {
        assertFalse(spec.acceptsVolume(BigDecimal("0")))
        assertFalse(spec.acceptsVolume(BigDecimal("0.015")))
        assertFalse(spec.acceptsVolume(BigDecimal("50.01")))
    }

    @Test fun validateVolumeReturnsValueOnlyWhenBrokerRulesMatch() {
        assertEquals(0, spec.validateVolume(BigDecimal("0.10")).compareTo(BigDecimal("0.10")))
        try {
            spec.validateVolume(BigDecimal("0.105"))
            fail("Off-step volume must be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected: broker volume increment is explicit and enforced.
        }
    }

    @Test fun rejectsMissingOrInvalidInstrumentMetadata() {
        try {
            spec.copy(contractMultiplier = BigDecimal.ZERO)
            fail("Non-positive contract multiplier must be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }
}
