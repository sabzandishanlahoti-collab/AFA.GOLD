package com.afa.gold.core

import java.math.BigDecimal
import org.junit.Assert.*
import org.junit.Test

class PaperTradingEngineTest {
    private val config = PaperTradingConfig(
        startingBalance = BigDecimal("10000"),
        currency = "USD",
        contractMultiplier = BigDecimal("100"),
        commissionPerLotPerSide = BigDecimal("2"),
        feesPerLotPerSide = BigDecimal("0.5")
    )
    private val quote = PositionMarketQuote(BigDecimal("2000.00"), BigDecimal("2000.20"))

    @Test fun longOpensAtAskAndClosesAtBidWithAllCostsInNetResult() {
        val engine = PaperTradingEngine(config)
        assertTrue(engine.open("L1", "XAUUSD", PositionSide.LONG, BigDecimal("1"), quote, 1).accepted)
        val opened = engine.snapshot().book.openPositions.single()
        assertEquals(0, opened.entryPrice.compareTo(BigDecimal("2000.20")))
        assertEquals(0, opened.costs.compareTo(BigDecimal("2.5")))

        val closeQuote = PositionMarketQuote(BigDecimal("2001.20"), BigDecimal("2001.40"))
        assertTrue(engine.close("L1", closeQuote, 2).accepted)
        val closed = engine.snapshot().book.positions.single()
        assertEquals(PositionStatus.CLOSED, closed.status)
        // $100 gross - $2.50 opening costs - $2.50 closing costs.
        assertEquals(0, closed.netProfitLoss.compareTo(BigDecimal("95.00")))
        assertEquals(0, engine.snapshot().balance.compareTo(BigDecimal("10095.00")))
        assertEquals(0, engine.snapshot().history.summary().netProfitLoss.compareTo(BigDecimal("95.00")))
    }

    @Test fun shortOpensAtBidAndClosesAtAsk() {
        val engine = PaperTradingEngine(config)
        assertTrue(engine.open("S1", "XAUUSD", PositionSide.SHORT, BigDecimal("1"), quote, 1).accepted)
        assertEquals(0, engine.snapshot().book.openPositions.single().entryPrice.compareTo(BigDecimal("2000.00")))
        val closeQuote = PositionMarketQuote(BigDecimal("1999.00"), BigDecimal("1999.20"))
        assertTrue(engine.close("S1", closeQuote, 2).accepted)
        assertEquals(0, engine.snapshot().book.positions.single().netProfitLoss.compareTo(BigDecimal("75.00")))
    }

    @Test fun floatingEquityUsesBidForLongAndIncludesOpeningCosts() {
        val engine = PaperTradingEngine(config)
        assertTrue(engine.open("L1", "XAUUSD", PositionSide.LONG, BigDecimal("1"), quote, 1).accepted)
        val account = engine.accountSnapshot(mapOf(
            "XAUUSD" to PositionMarketQuote(BigDecimal("2001.00"), BigDecimal("2001.20"))
        ))
        // $80 unrealized gross less $2.50 opening costs.
        assertEquals(0, account.floatingNetProfitLoss.compareTo(BigDecimal("77.50")))
        assertEquals(0, account.equity.compareTo(BigDecimal("10077.50")))
    }

    @Test fun invalidQuoteAndDuplicatePositionAreRejected() {
        val engine = PaperTradingEngine(config)
        assertEquals(PaperTradingError.INVALID_INPUT,
            engine.open("L1", "XAUUSD", PositionSide.LONG, BigDecimal.ONE,
                PositionMarketQuote(BigDecimal.ZERO, BigDecimal.ONE), 1).error)
        assertTrue(engine.open("L1", "XAUUSD", PositionSide.LONG, BigDecimal.ONE, quote, 1).accepted)
        assertEquals(PaperTradingError.POSITION_BOOK_REJECTED,
            engine.open("L1", "XAUUSD", PositionSide.LONG, BigDecimal.ONE, quote, 2).error)
    }

    @Test fun missingQuoteDoesNotInventFloatingProfit() {
        val engine = PaperTradingEngine(config)
        assertTrue(engine.open("L1", "XAUUSD", PositionSide.LONG, BigDecimal.ONE, quote, 1).accepted)
        val account = engine.accountSnapshot(emptyMap())
        assertEquals(0, account.floatingNetProfitLoss.compareTo(BigDecimal.ZERO))
    }
}
