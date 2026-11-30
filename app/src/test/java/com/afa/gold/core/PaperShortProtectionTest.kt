package com.afa.gold.core

import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaperShortProtectionTest {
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

    private fun engine() = PaperTradingEngine(
        PaperTradingConfig(
            startingBalance = BigDecimal("10000"),
            currency = "USD",
            contractMultiplier = spec.contractMultiplier,
            commissionPerLotPerSide = BigDecimal("3.5"),
            feesPerLotPerSide = BigDecimal("0.5"),
            instrumentSpec = spec
        )
    )

    @Test
    fun shortOpensAtBidAndClosesAtAskWithBothSidesCosts() {
        val engine = engine()
        val opened = engine.open(
            positionId = "SHORT-1",
            symbol = "XAUUSD",
            side = PositionSide.SHORT,
            volume = BigDecimal("0.10"),
            quote = PositionMarketQuote(BigDecimal("2000.00"), BigDecimal("2000.20")),
            timestampMillis = 1
        )
        assertTrue(opened.accepted)
        assertEquals(0, opened.state.book.openPositions.single().entryPrice.compareTo(BigDecimal("2000.00")))

        val closed = engine.close(
            positionId = "SHORT-1",
            quote = PositionMarketQuote(BigDecimal("1999.00"), BigDecimal("1999.20")),
            timestampMillis = 2
        )
        assertTrue(closed.accepted)
        assertTrue(closed.state.book.openPositions.isEmpty())
        assertEquals(2, closed.state.history.all().size)
        // $8 gross less $0.40 entry and $0.40 exit costs.
        assertEquals(0, closed.state.balance.compareTo(BigDecimal("10007.2")))
        assertEquals(0, closed.state.history.all().first().price.compareTo(BigDecimal("1999.20")))
    }

    @Test
    fun shortTakeProfitTriggersOnAskAndClosesAtExecutableAsk() {
        val engine = engine()
        val opened = engine.open(
            positionId = "SHORT-TP",
            symbol = "XAUUSD",
            side = PositionSide.SHORT,
            volume = BigDecimal("0.10"),
            quote = PositionMarketQuote(BigDecimal("2000.00"), BigDecimal("2000.20")),
            timestampMillis = 10,
            stopLoss = BigDecimal("2001.00"),
            takeProfit = BigDecimal("1998.00")
        )
        assertTrue(opened.accepted)

        val protection = engine.processProtection(
            quoteBySymbol = mapOf(
                "XAUUSD" to PositionMarketQuote(BigDecimal("1997.70"), BigDecimal("1997.90"))
            ),
            timestampMillis = 20
        )
        assertTrue(protection.accepted)
        assertEquals(listOf("SHORT-TP"), protection.triggeredPositionIds)
        assertTrue(protection.state.book.openPositions.isEmpty())
        assertEquals(0, protection.state.balance.compareTo(BigDecimal("10020.2")))
        assertEquals(0, protection.state.history.all().first().price.compareTo(BigDecimal("1997.90")))
        assertEquals(DealReason.TAKE_PROFIT, protection.state.history.all().first().reason)
    }
}
