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

    @Test fun approvedPaperSignalOpensAndStopLossClosesWithNetBalanceAndHistoryUpdated() {
        val engine = PaperTradingEngine(config)
        val now = 20_000L
        val candidate = SignalCandidate(
            symbol = "XAUUSD",
            side = PositionSide.LONG,
            entryPrice = BigDecimal("2000.20"),
            stopLoss = BigDecimal("1999.00"),
            takeProfit = BigDecimal("2002.60"),
            createdAtMillis = now - 1_000L,
            expiresAtMillis = now + 14_000L,
            rationale = "Integration test: unanimous six-engine paper approval"
        )
        val reports = EngineName.entries.map { name ->
            EngineReport(name, "Approved for paper integration test", true, EngineApproval.APPROVE)
        }
        val evaluation = SignalGate().evaluate(
            reports = reports,
            candidate = candidate,
            quote = com.afa.gold.broker.Quote("XAUUSD", 2000.00, 2000.20, now),
            expectedSymbol = "XAUUSD",
            nowMillis = now
        )
        assertTrue("Signal must pass all six engine and quote gates", evaluation.accepted)

        val opened = PaperSignalExecutor().execute(
            evaluation = evaluation,
            engine = engine,
            volume = BigDecimal("0.10"),
            quote = quote,
            quoteTimestampMillis = now,
            nowMillis = now
        )
        assertTrue("Approved signal must open a paper position", opened.accepted)
        assertEquals(1, opened.snapshot.book.openPositions.size)
        assertEquals(1, opened.snapshot.history.all().size)

        val protected = engine.processProtection(
            quoteBySymbol = mapOf(
                "XAUUSD" to PositionMarketQuote(BigDecimal("1998.90"), BigDecimal("1999.10"))
            ),
            timestampMillis = now + 1_000L
        )
        assertTrue("Valid stop-loss quote should be processed", protected.accepted)
        assertEquals(listOfNotNull(opened.positionId), protected.triggeredPositionIds)
        assertTrue(protected.state.book.openPositions.isEmpty())
        assertEquals(2, protected.state.history.all().size)
        assertEquals(0, protected.state.balance.compareTo(BigDecimal("9987")) )
        assertTrue("Stop-loss must realize a net loss",
            protected.state.history.summary().netProfitLoss < BigDecimal.ZERO)
    }

}
