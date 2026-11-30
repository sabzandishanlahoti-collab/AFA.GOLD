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
        // $80 gross less $2.50 opening and $2.50 estimated closing costs.
        assertEquals(0, account.floatingNetProfitLoss.compareTo(BigDecimal("75.00")))
        assertEquals(0, account.equity.compareTo(BigDecimal("10075.00")))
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

    @Test fun closeAllClosesEveryPositionAndRecordsEachNetDeal() {
        val engine = PaperTradingEngine(config)
        assertTrue(engine.open("L1", "XAUUSD", PositionSide.LONG, BigDecimal.ONE, quote, 1).accepted)
        assertTrue(engine.open("S1", "XAUUSD", PositionSide.SHORT, BigDecimal.ONE, quote, 2).accepted)

        val result = engine.closeAll(
            mapOf("XAUUSD" to PositionMarketQuote(BigDecimal("2001.00"), BigDecimal("2001.20"))),
            3
        )

        assertTrue(result.accepted)
        assertEquals(setOf("L1", "S1"), result.closedPositionIds.toSet())
        assertTrue(result.state.book.openPositions.isEmpty())
        assertEquals(4, result.state.history.all().size)
        assertEquals(2, result.state.history.all().count { it.entry == DealEntry.OUT })
    }

    @Test fun closeAllRejectsMissingSymbolQuoteWithoutPartiallyClosingPositions() {
        val engine = PaperTradingEngine(config)
        assertTrue(engine.open("L1", "XAUUSD", PositionSide.LONG, BigDecimal.ONE, quote, 1).accepted)
        assertTrue(engine.open("S1", "EURUSD", PositionSide.SHORT, BigDecimal.ONE, quote, 2).accepted)

        val result = engine.closeAll(
            mapOf("XAUUSD" to PositionMarketQuote(BigDecimal("2001.00"), BigDecimal("2001.20"))),
            3
        )

        assertFalse(result.accepted)
        assertEquals(PaperTradingError.INVALID_QUOTE, result.error)
        assertEquals(setOf("L1", "S1"), result.state.book.openPositions.map { it.id }.toSet())
        assertEquals(2, result.state.history.all().size)
    }

    @Test fun floatingEquityIncludesEstimatedClosingCostsForNetProfit() {
        val engine = PaperTradingEngine(config)
        assertTrue(engine.open("L1", "XAUUSD", PositionSide.LONG, BigDecimal.ONE, quote, 1).accepted)
        val account = engine.accountSnapshot(mapOf(
            "XAUUSD" to PositionMarketQuote(BigDecimal("2001.00"), BigDecimal("2001.20"))
        ))
        // $80 gross minus both opening and estimated closing costs ($5 total).
        assertEquals(0, account.floatingNetProfitLoss.compareTo(BigDecimal("75.00")))
        assertEquals(0, account.equity.compareTo(BigDecimal("10075.00")))
    }

    @Test fun floatingEquityUsesAskForShortAndIncludesBothSidesCosts() {
        val engine = PaperTradingEngine(config)
        assertTrue(engine.open("S-FLOAT", "XAUUSD", PositionSide.SHORT, BigDecimal.ONE, quote, 1).accepted)
        val account = engine.accountSnapshot(mapOf(
            "XAUUSD" to PositionMarketQuote(BigDecimal("1999.00"), BigDecimal("1999.20"))
        ))
        // $80 gross less $2.50 opening and $2.50 estimated closing costs.
        assertEquals(0, account.floatingNetProfitLoss.compareTo(BigDecimal("75.00")))
        assertEquals(0, account.equity.compareTo(BigDecimal("10075.00")))
    }

    @Test fun shortStopLossTriggersOnAskAndRecordsStopLossReason() {
        val engine = PaperTradingEngine(config)
        assertTrue(engine.open(
            "S-SL", "XAUUSD", PositionSide.SHORT, BigDecimal.ONE, quote, 1,
            stopLoss = BigDecimal("2001.00"), takeProfit = BigDecimal("1990.00")
        ).accepted)
        val result = engine.processProtection(
            mapOf("XAUUSD" to PositionMarketQuote(BigDecimal("2001.00"), BigDecimal("2001.20"))),
            2
        )
        assertTrue(result.accepted)
        assertEquals(listOf("S-SL"), result.triggeredPositionIds)
        assertEquals(PositionStatus.CLOSED, result.state.book.positions.single().status)
        assertEquals(DealReason.STOP_LOSS, result.state.history.all().first().reason)
        assertEquals(0, result.state.history.all().first().price.compareTo(BigDecimal("2001.20")))
        assertEquals(0, result.state.balance.compareTo(BigDecimal("9875.00")))
    }

    @Test fun missingQuoteDoesNotInventFloatingProfit() {
        val engine = PaperTradingEngine(config)
        assertTrue(engine.open("L1", "XAUUSD", PositionSide.LONG, BigDecimal.ONE, quote, 1).accepted)
        val account = engine.accountSnapshot(emptyMap())
        assertEquals(0, account.floatingNetProfitLoss.compareTo(BigDecimal.ZERO))
    }
    @Test fun engineCanRestoreSnapshotIncludingOpenPositionsAndHistory() {
        val original = PaperTradingEngine(config)
        assertTrue(original.open("L-RESTORE", "XAUUSD", PositionSide.LONG, BigDecimal.ONE, quote, 11).accepted)
        val restored = PaperTradingEngine(config, initialSnapshot = original.snapshot())
        assertEquals(0, restored.snapshot().balance.compareTo(BigDecimal("10000")))
        assertEquals("L-RESTORE", restored.snapshot().book.openPositions.single().id)
        assertEquals(1, restored.snapshot().history.all().size)
        assertTrue(restored.close("L-RESTORE", PositionMarketQuote(BigDecimal("2001"), BigDecimal("2001.2")), 12).accepted)
        assertEquals(0, restored.snapshot().balance.compareTo(BigDecimal("10075")))
    }

    @Test fun longStopLossClosesAtBidAndRealizesNetResult() {
        val engine = PaperTradingEngine(config)
        assertTrue(engine.open(
            "L-SL", "XAUUSD", PositionSide.LONG, BigDecimal.ONE, quote, 1,
            stopLoss = BigDecimal("1999.00"), takeProfit = BigDecimal("2010.00")
        ).accepted)
        val result = engine.processProtection(
            mapOf("XAUUSD" to PositionMarketQuote(BigDecimal("1998.90"), BigDecimal("1999.10"))),
            2
        )
        assertTrue(result.accepted)
        assertEquals(listOf("L-SL"), result.triggeredPositionIds)
        assertEquals(PositionStatus.CLOSED, result.state.book.positions.single().status)
        assertEquals(DealReason.STOP_LOSS, result.state.history.all().first().reason)
        assertEquals(0, result.state.balance.compareTo(BigDecimal("9865.00")))
    }

    @Test fun shortTakeProfitTriggersOnAskAndClosesPosition() {
        val engine = PaperTradingEngine(config)
        assertTrue(engine.open(
            "S-TP", "XAUUSD", PositionSide.SHORT, BigDecimal.ONE, quote, 1,
            stopLoss = BigDecimal("2010.00"), takeProfit = BigDecimal("1990.00")
        ).accepted)
        val result = engine.processProtection(
            mapOf("XAUUSD" to PositionMarketQuote(BigDecimal("1989.80"), BigDecimal("1990.00"))),
            2
        )
        assertTrue(result.accepted)
        assertEquals(listOf("S-TP"), result.triggeredPositionIds)
        assertEquals(PositionStatus.CLOSED, result.state.book.positions.single().status)
    }

    @Test fun invalidProtectiveLevelsAreRejectedAtEntry() {
        val engine = PaperTradingEngine(config)
        val result = engine.open(
            "L-BAD", "XAUUSD", PositionSide.LONG, BigDecimal.ONE, quote, 1,
            stopLoss = BigDecimal("2001.00"), takeProfit = BigDecimal("1999.00")
        )
        assertFalse(result.accepted)
        assertEquals(PaperTradingError.INVALID_INPUT, result.error)
        assertTrue(result.state.book.openPositions.isEmpty())
    }

    @Test fun protectionWaitsForQuotesForEveryProtectedSymbolWithoutPartialClose() {
        val engine = PaperTradingEngine(config)
        assertTrue(engine.open(
            "L1", "XAUUSD", PositionSide.LONG, BigDecimal.ONE, quote, 1,
            stopLoss = BigDecimal("1999.00")
        ).accepted)
        assertTrue(engine.open(
            "L2", "EURUSD", PositionSide.LONG, BigDecimal.ONE, quote, 1,
            stopLoss = BigDecimal("1999.00")
        ).accepted)
        val result = engine.processProtection(
            mapOf("XAUUSD" to PositionMarketQuote(BigDecimal("1998.00"), BigDecimal("1998.20"))),
            2
        )
        assertFalse(result.accepted)
        assertTrue(result.triggeredPositionIds.isEmpty())
        assertEquals(2, result.state.book.openPositions.size)
    }


}
