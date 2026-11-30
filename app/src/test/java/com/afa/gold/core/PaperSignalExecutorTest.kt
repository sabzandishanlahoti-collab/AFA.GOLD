package com.afa.gold.core

import java.math.BigDecimal
import org.junit.Assert.*
import org.junit.Test

class PaperSignalExecutorTest {
    private val spec = PaperInstrumentSpec(
        symbol = "XAUUSD", contractMultiplier = BigDecimal("100"),
        volumeMinimum = BigDecimal("0.01"), volumeMaximum = BigDecimal("10"),
        volumeStep = BigDecimal("0.01"), tickSize = BigDecimal("0.01"),
        tickValuePerLot = BigDecimal("1"), quoteCurrency = "USD"
    )
    private val engine = PaperTradingEngine(
        PaperTradingConfig(BigDecimal("10000"), "USD", BigDecimal("100"), instrumentSpec = spec)
    )
    private val quote = PositionMarketQuote(BigDecimal("2000.00"), BigDecimal("2000.20"))
    private val candidate = SignalCandidate(
        "XAUUSD", PositionSide.LONG, BigDecimal("2000.20"),
        BigDecimal("1999.00"), BigDecimal("2002.60"),
        10_000L, 25_000L, "six-engine test approval"
    )
    private val evaluation = SignalEvaluation(
        true, candidate, engineReports = EngineName.entries.map {
            EngineReport(it, "approved", true, EngineApproval.APPROVE)
        }
    )

    @Test fun approvedFreshSignalOpensOneProtectedPaperPosition() {
        val result = PaperSignalExecutor().execute(evaluation, engine, BigDecimal("0.10"), quote, 11_000L, 11_000L)
        assertTrue(result.accepted)
        val position = result.snapshot.book.openPositions.single()
        assertEquals(PositionSide.LONG, position.side)
        assertEquals(0, position.stopLoss!!.compareTo(BigDecimal("1999.00")))
        assertEquals(0, position.takeProfit!!.compareTo(BigDecimal("2002.60")))
    }
    @Test fun unapprovedSignalCannotOpenPosition() {
        val result = PaperSignalExecutor().execute(evaluation.copy(accepted = false), engine, BigDecimal("0.10"), quote, 11_000L, 11_000L)
        assertFalse(result.accepted)
        assertEquals(PaperSignalExecutionRejection.SIGNAL_NOT_APPROVED, result.rejection)
        assertTrue(result.snapshot.book.openPositions.isEmpty())
    }
    @Test fun staleQuoteCannotOpenPosition() {
        val result = PaperSignalExecutor().execute(evaluation, engine, BigDecimal("0.10"), quote, 1_000L, 11_000L)
        assertFalse(result.accepted)
        assertEquals(PaperSignalExecutionRejection.STALE_OR_INVALID_QUOTE, result.rejection)
    }
    @Test fun changedExecutablePriceCannotOpenPosition() {
        val changed = PositionMarketQuote(BigDecimal("2000.10"), BigDecimal("2000.30"))
        val result = PaperSignalExecutor().execute(evaluation, engine, BigDecimal("0.10"), changed, 11_000L, 11_000L)
        assertFalse(result.accepted)
        assertEquals(PaperSignalExecutionRejection.ENTRY_PRICE_CHANGED, result.rejection)
    }
    @Test fun duplicateSignalCannotCreateSecondPosition() {
        val executor = PaperSignalExecutor()
        val first = executor.execute(evaluation, engine, BigDecimal("0.10"), quote, 11_000L, 11_000L)
        val second = executor.execute(evaluation, engine, BigDecimal("0.10"), quote, 11_001L, 11_001L)
        assertTrue(first.accepted)
        assertFalse(second.accepted)
        assertEquals(PaperSignalExecutionRejection.DUPLICATE_SIGNAL, second.rejection)
        assertEquals(1, second.snapshot.book.openPositions.size)
    }
    @Test fun closedSignalCannotReopenWhileOriginalSignalIsStillValid() {
        val executor = PaperSignalExecutor()
        val first = executor.execute(evaluation, engine, BigDecimal("0.10"), quote, 11_000L, 11_000L)
        assertTrue(first.accepted)
        val closed = engine.close(first.positionId!!, quote, 11_200L)
        assertTrue(closed.accepted)

        val repeated = executor.execute(evaluation, engine, BigDecimal("0.10"), quote, 11_300L, 11_300L)
        assertFalse(repeated.accepted)
        assertEquals(PaperSignalExecutionRejection.DUPLICATE_SIGNAL, repeated.rejection)
        assertTrue(repeated.snapshot.book.openPositions.isEmpty())
        assertEquals(2, repeated.snapshot.history.all().size)
    }

    @Test fun invalidVolumeCannotOpenPosition() {
        val result = PaperSignalExecutor().execute(evaluation, engine, BigDecimal("0.015"), quote, 11_000L, 11_000L)
        assertFalse(result.accepted)
        assertEquals(PaperSignalExecutionRejection.INVALID_VOLUME, result.rejection)
    }
}
