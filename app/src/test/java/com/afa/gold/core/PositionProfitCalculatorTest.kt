package com.afa.gold.core

import java.math.BigDecimal
import org.junit.Assert.*
import org.junit.Test

class PositionProfitCalculatorTest {
    private fun amount(value: String) = BigDecimal(value)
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
        assertEquals(amount("2010.00"), result.exitPrice)
        assertEquals(amount("100.000"), result.grossProfitLoss)
        assertEquals(amount("98.000"), result.netProfitLoss)
    }

    @Test
    fun shortUsesAskAndSubtractsAllSuppliedCosts() {
        val result = PositionProfitCalculator().calculate(
            position(PositionSide.SHORT),
            PositionMarketQuote(amount("1990.00"), amount("1991.00")),
            amount("100")
        )!!
        assertEquals(amount("1991.00"), result.exitPrice)
        assertEquals(amount("90.000"), result.grossProfitLoss)
        assertEquals(amount("88.000"), result.netProfitLoss)
    }

    @Test
    fun losingPositionRemainsNegativeAfterCosts() {
        val result = PositionProfitCalculator().calculate(
            position(PositionSide.LONG, "1.50"),
            PositionMarketQuote(amount("1990.00"), amount("1991.00")),
            amount("100")
        )!!
        assertEquals(amount("-101.500"), result.netProfitLoss)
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
}
