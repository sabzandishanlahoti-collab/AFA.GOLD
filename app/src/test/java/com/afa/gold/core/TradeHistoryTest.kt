package com.afa.gold.core

import java.math.BigDecimal
import org.junit.Assert.*
import org.junit.Test

class TradeHistoryTest {
    private fun n(value: String) = BigDecimal(value)
    private fun assertDecimal(expected: String, actual: BigDecimal) {
        assertEquals(0, n(expected).compareTo(actual))
    }
    private fun deal(
        id: String,
        position: String = "P1",
        symbol: String = "XAUUSD",
        side: PositionSide = PositionSide.LONG,
        time: Long,
        gross: String = "10",
        commission: String = "1",
        swap: String = "0.5",
        fees: String = "0.5"
    ) = TradeDeal(
        dealId = id, orderId = "O-$id", positionId = position,
        symbol = symbol, side = side, entry = DealEntry.OUT,
        volume = n("0.1"), price = n("2000"),
        grossProfitLoss = n(gross), commission = n(commission),
        swap = n(swap), fees = n(fees), timestampMillis = time
    )

    @Test fun historyCalculatesNetAfterCommissionSwapAndFees() {
        val summary = TradeHistory(listOf(deal("D1", time = 10))).summary()
        assertDecimal("10", summary.grossProfitLoss)
        assertDecimal("1", summary.commission)
        assertDecimal("0.5", summary.swap)
        assertDecimal("0.5", summary.fees)
        assertDecimal("9", summary.netProfitLoss)
    }

    @Test fun historySortsNewestFirstAndFiltersBySymbolAndDate() {
        val history = TradeHistory(listOf(
            deal("D1", symbol = "XAUUSD", time = 10),
            deal("D2", symbol = "EURUSD", time = 30),
            deal("D3", symbol = "XAUUSD", time = 20)
        ))
        val selected = history.filter(TradeHistoryFilter(symbol = "xauusd", fromMillis = 15, toMillis = 25))
        assertEquals(listOf("D3"), selected.map { it.dealId })
        assertEquals(listOf("D2", "D3", "D1"), history.all().map { it.dealId })
    }

    @Test fun historySummarySeparatesWinningAndLosingDeals() {
        val history = TradeHistory(listOf(
            deal("WIN", time = 1, gross = "10"),
            deal("LOSS", time = 2, gross = "-10", commission = "1", swap = "0", fees = "0")
        ))
        val summary = history.summary()
        assertEquals(1, summary.winningDeals)
        assertEquals(1, summary.losingDeals)
        // WIN nets +9; LOSS nets -11; combined net is -2.
        assertDecimal("-2", summary.netProfitLoss)
    }

    @Test(expected = IllegalArgumentException::class)
    fun duplicateDealIdCannotBeAppended() {
        TradeHistory(listOf(deal("D1", time = 1))).append(deal("D1", time = 2))
    }

    @Test fun emptyHistoryReturnsZeroTotals() {
        val summary = TradeHistory().summary()
        assertEquals(0, summary.dealCount)
        assertDecimal("0", summary.netProfitLoss)
    }
}

class PortfolioProfitCalculatorTest {
    private fun n(value: String) = BigDecimal(value)
    private fun assertDecimal(expected: String, actual: BigDecimal) {
        assertEquals(0, n(expected).compareTo(actual))
    }
    private fun position(id: String, side: PositionSide, entry: String) = Position(
        id = id, side = side, initialVolume = n("0.1"),
        remainingVolume = n("0.1"), entryPrice = n(entry),
        costs = n("1"), openedAtMillis = 1
    )

    @Test fun portfolioShowsCombinedFloatingNetProfitAcrossLongAndShort() {
        val positions = listOf(
            position("LONG-1", PositionSide.LONG, "2000"),
            position("SHORT-1", PositionSide.SHORT, "2010")
        )
        val summary = PortfolioProfitCalculator().calculate(
            positions,
            mapOf("XAUUSD" to PositionMarketQuote(n("2005"), n("2006"))),
            mapOf("XAUUSD" to n("100")),
            mapOf("LONG-1" to "XAUUSD", "SHORT-1" to "XAUUSD")
        )
        // Long: (2005-2000)*0.1*100 = 50; short: (2010-2006)*0.1*100 = 40.
        assertDecimal("90", summary.grossProfitLoss)
        assertDecimal("2", summary.costs)
        assertDecimal("88", summary.netProfitLoss)
        assertTrue(summary.rejectedPositionIds.isEmpty())
    }

    @Test fun missingQuoteOrInstrumentSpecificationIsReportedNotGuessed() {
        val summary = PortfolioProfitCalculator().calculate(
            listOf(position("P1", PositionSide.LONG, "2000")),
            emptyMap(), emptyMap(), mapOf("P1" to "XAUUSD")
        )
        assertEquals(listOf("P1"), summary.rejectedPositionIds)
        assertDecimal("0", summary.netProfitLoss)
    }
}
