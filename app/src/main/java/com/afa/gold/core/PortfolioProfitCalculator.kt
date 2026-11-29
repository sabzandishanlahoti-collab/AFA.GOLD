package com.afa.gold.core

import java.math.BigDecimal

data class PortfolioProfitSummary(
    val positions: List<Pair<String, PositionProfitResult>>,
    val grossProfitLoss: BigDecimal,
    val costs: BigDecimal,
    val netProfitLoss: BigDecimal,
    val rejectedPositionIds: List<String>
)

/** Aggregates current floating P/L for all open positions using broker quotes. */
class PortfolioProfitCalculator(
    private val positionCalculator: PositionProfitCalculator = PositionProfitCalculator()
) {
    fun calculate(
        positions: List<Position>,
        quotesBySymbol: Map<String, PositionMarketQuote>,
        contractMultipliersBySymbol: Map<String, BigDecimal>,
        symbolByPositionId: Map<String, String>
    ): PortfolioProfitSummary {
        val results = mutableListOf<Pair<String, PositionProfitResult>>()
        val rejected = mutableListOf<String>()
        positions.filter { it.status == PositionStatus.OPEN }.forEach { position ->
            val symbol = symbolByPositionId[position.id]
            val quote = symbol?.let(quotesBySymbol::get)
            val multiplier = symbol?.let(contractMultipliersBySymbol::get)
            val result = if (quote != null && multiplier != null) {
                positionCalculator.calculate(position, quote, multiplier)
            } else null
            if (result == null) rejected += position.id else results += position.id to result
        }
        val gross = results.fold(BigDecimal.ZERO) { total, item -> total + item.second.grossProfitLoss }
        val costs = results.fold(BigDecimal.ZERO) { total, item -> total + item.second.costs }
        val net = results.fold(BigDecimal.ZERO) { total, item -> total + item.second.netProfitLoss }
        return PortfolioProfitSummary(results, gross, costs, net, rejected)
    }
}
