package com.afa.gold.core

import java.math.BigDecimal
import java.math.MathContext

data class PositionMarketQuote(
    val bid: BigDecimal,
    val ask: BigDecimal
)

data class PositionProfitResult(
    val exitPrice: BigDecimal,
    val grossProfitLoss: BigDecimal,
    val costs: BigDecimal,
    val netProfitLoss: BigDecimal
)

/**
 * Values an open position using an explicit contract multiplier supplied by
 * the trusted instrument specification. Long positions close at bid; shorts
 * close at ask. No contract size or currency conversion is assumed here.
 */
class PositionProfitCalculator {
    fun calculate(
        position: Position,
        quote: PositionMarketQuote,
        contractMultiplier: BigDecimal
    ): PositionProfitResult? {
        if (position.status != PositionStatus.OPEN ||
            position.remainingVolume <= BigDecimal.ZERO ||
            quote.bid <= BigDecimal.ZERO ||
            quote.ask <= BigDecimal.ZERO ||
            quote.ask < quote.bid ||
            contractMultiplier <= BigDecimal.ZERO
        ) return null

        val exitPrice = when (position.side) {
            PositionSide.LONG -> quote.bid
            PositionSide.SHORT -> quote.ask
        }
        val priceDifference = when (position.side) {
            PositionSide.LONG -> exitPrice - position.entryPrice
            PositionSide.SHORT -> position.entryPrice - exitPrice
        }
        val gross = priceDifference
            .multiply(position.remainingVolume)
            .multiply(contractMultiplier)
        val net = gross - position.costs
        return PositionProfitResult(
            exitPrice = exitPrice,
            grossProfitLoss = gross,
            costs = position.costs,
            netProfitLoss = net
        )
    }
    fun calculate(
        position: Position,
        quote: PositionMarketQuote,
        instrument: PaperInstrumentSpec
    ): PositionProfitResult? {
        if (instrument.tickSize <= BigDecimal.ZERO || instrument.tickValuePerLot <= BigDecimal.ZERO) return null
        val valuePerPriceUnit = instrument.tickValuePerLot.divide(instrument.tickSize, MathContext.DECIMAL128)
        return calculate(position, quote, valuePerPriceUnit)
    }

}
