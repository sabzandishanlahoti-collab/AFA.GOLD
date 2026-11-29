package com.afa.gold.core

import java.math.BigDecimal
import org.junit.Assert.*
import org.junit.Test

class PositionProfitCalculatorTest {
    private fun amount(value: String) = BigDecimal(value)
    private fun assertDecimal(expected: String, actual: BigDecimal) =
        assertEquals(0, amount(expected).compareTo(actual))
    private fun position(side: PositionSide, costs: String = "2.00") = Position(
        id = "P1",
        side = side,
        initialVolume = amount("0.10"),
        remainingVolume = amount("0.10"),
        entryPrice = amount("2000.00"),
        costs = amount(costs),
        openedAtMillis = 1L
    )

    @Test
    fun longUsesBidAndSubtractsAllSuppliedCosts() {
        val result = PositionProfitCalculator().calculate(
            position(PositionSide.LONG),
            PositionMarketQuote(amount("2010.00"), amount("2011.00")),
            amount("100")
        )!!
        assertDecimal("2010.00", result.exitPrice)
        assertDecimal("100", result.grossProfitLoss)
        assertDecimal("98", result.netProfitLoss)
    }

    @Test
    fun shortUsesAskAndSubtractsAllSuppliedCosts() {
        val result = PositionProfitCalculator().calculate(
            position(PositionSide.SHORT),
            PositionMarketQuote(amount("1990.00"), amount("1991.00")),
            amount("100")
        )!!
        assertDecimal("1991.00", result.exitPrice)
        assertDecimal("90", result.grossProfitLoss)
        assertDecimal("88", result.netProfitLoss)
    }

    @Test
    fun losingPositionRemainsNegativeAfterCosts() {
        val result = PositionProfitCalculator().calculate(
            position(PositionSide.LONG, "1.50"),
            PositionMarketQuote(amount("1990.00"), amount("1991.00")),
            amount("100")
        )!!
        assertDecimal("-101.5", result.netProfitLoss)
    }

    @Test
    fun invalidQuoteOrUnspecifiedMultiplierIsRejected() {
        val calculator = PositionProfitCalculator()
        assertNull(calculator.calculate(
            position(PositionSide.LONG),
            PositionMarketQuote(amount("2012"), amount("2011")),
            amount("100")
        ))
        assertNull(calculator.calculate(
            position(PositionSide.LONG),
            PositionMarketQuote(amount("2010"), amount("2011")),
            BigDecimal.ZERO
        ))
    }

    @Test
    fun closedPositionCannotBeMarkedAsLiveProfit() {
        val closed = position(PositionSide.LONG).copy(
            remainingVolume = BigDecimal.ZERO,
            status = PositionStatus.CLOSED
        )
        assertNull(PositionProfitCalculator().calculate(
            closed,
            PositionMarketQuote(amount("2010"), amount("2011")),
            amount("100")
        ))
    }
    @Test
    fun instrumentMetadataUsesTickValuePerLotAndTickSize() {
        val instrument = PaperInstrumentSpec(
            symbol = "XAUUSD",
            contractMultiplier = amount("100"),
            volumeMinimum = amount("0.01"),
            volumeMaximum = amount("10"),
            volumeStep = amount("0.01"),
            tickSize = amount("0.01"),
            tickValuePerLot = amount("1"),
            quoteCurrency = "USD"
        )
        val result = PositionProfitCalculator().calculate(
            position(PositionSide.LONG),
            PositionMarketQuote(amount("2010.00"), amount("2011.00")),
            instrument
        )!!
        assertDecimal("100", result.grossProfitLoss)
    }

}
