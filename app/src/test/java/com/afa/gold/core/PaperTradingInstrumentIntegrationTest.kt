package com.afa.gold.core

import java.math.BigDecimal
import org.junit.Assert.*
import org.junit.Test

class PaperTradingInstrumentIntegrationTest {
    private val spec = PaperInstrumentSpec(
        symbol = "XAUUSD",
        contractMultiplier = BigDecimal("100"),
        volumeMinimum = BigDecimal("0.01"),
        volumeMaximum = BigDecimal("10"),
        volumeStep = BigDecimal("0.01"),
        tickSize = BigDecimal("0.01"),
        tickValuePerLot = BigDecimal("1"),
        quoteCurrency = "USD"
    )

    private val config = PaperTradingConfig(
        startingBalance = BigDecimal("10000"),
        currency = "USD",
        contractMultiplier = spec.contractMultiplier,
        instrumentSpec = spec
    )

    private val quote = PositionMarketQuote(BigDecimal("2000.00"), BigDecimal("2000.20"))

    @Test fun engineAcceptsOnlyConfiguredSymbolAndBrokerVolumeSteps() {
        val engine = PaperTradingEngine(config)
        assertTrue(engine.open("P1", "XAUUSD", PositionSide.LONG, BigDecimal("0.10"), quote, 1).accepted)
        assertEquals(PaperTradingError.INVALID_INPUT,
            engine.open("P2", "EURUSD", PositionSide.LONG, BigDecimal("0.10"), quote, 2).error)
        assertEquals(PaperTradingError.INVALID_INPUT,
            engine.open("P3", "XAUUSD", PositionSide.LONG, BigDecimal("0.105"), quote, 3).error)
        assertEquals(1, engine.snapshot().book.openPositions.size)
    }

    @Test fun engineRejectsVolumeOutsideBrokerLimits() {
        val engine = PaperTradingEngine(config)
        assertEquals(PaperTradingError.INVALID_INPUT,
            engine.open("P1", "XAUUSD", PositionSide.LONG, BigDecimal("10.01"), quote, 1).error)
        assertTrue(engine.snapshot().book.openPositions.isEmpty())
    }

    @Test fun configRejectsContractMultiplierThatDisagreesWithInstrumentMetadata() {
        try {
            config.copy(contractMultiplier = BigDecimal("1"))
            fail("Mismatched multiplier must be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }
}
