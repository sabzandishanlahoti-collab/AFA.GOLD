package com.afa.gold.core

import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal

class PaperEngineStandbyTest {
    private val spec = PaperInstrumentSpec(
        symbol = "TEST",
        contractMultiplier = BigDecimal.ONE,
        volumeMinimum = BigDecimal("0.01"),
        volumeMaximum = BigDecimal("10"),
        volumeStep = BigDecimal("0.01"),
        tickSize = BigDecimal("0.01"),
        tickValuePerLot = BigDecimal.ONE,
        quoteCurrency = "USD"
    )

    @Test fun allRequirementsAreNeededForReady() {
        val state = PaperEngineStandby.assess(true, spec, 9_000L, 10_000L, true)
        assertTrue(state.readyForPaperOrders)
        assertTrue(state.missingRequirements.isEmpty())
    }

    @Test fun missingMetadataBlocksStandby() {
        val state = PaperEngineStandby.assess(true, null, 9_000L, 10_000L, true)
        assertFalse(state.readyForPaperOrders)
        assertTrue(state.missingRequirements.contains("Instrument metadata not configured"))
    }

    @Test fun staleOrFutureQuoteIsRejected() {
        assertFalse(PaperEngineStandby.assess(true, spec, 1_000L, 10_000L, true).quoteFresh)
        assertFalse(PaperEngineStandby.assess(true, spec, 11_000L, 10_000L, true).quoteFresh)
    }

    @Test fun unrecoveredAccountBlocksReadiness() {
        val state = PaperEngineStandby.assess(true, spec, 9_000L, 10_000L, false)
        assertFalse(state.readyForPaperOrders)
        assertTrue(state.missingRequirements.contains("Account recovery not confirmed"))
    }

    @Test fun missingEngineBlocksReadiness() {
        val state = PaperEngineStandby.assess(false, spec, 9_000L, 10_000L, true)
        assertFalse(state.readyForPaperOrders)
    }
}
