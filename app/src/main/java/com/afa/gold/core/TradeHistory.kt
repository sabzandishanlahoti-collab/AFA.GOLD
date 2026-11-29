package com.afa.gold.core

import java.math.BigDecimal

enum class DealEntry { IN, OUT, INOUT, OUT_BY }
enum class DealReason { CLIENT, EXPERT, STOP_LOSS, TAKE_PROFIT, STOP_OUT, ROLLOVER, COMMISSION, FEE, OTHER }

/**
 * Immutable broker-style deal record. Monetary values use the account currency.
 * commission and fees are non-negative charges; swap is signed (credit positive).
 */
data class TradeDeal(
    val dealId: String,
    val orderId: String?,
    val positionId: String,
    val symbol: String,
    val side: PositionSide,
    val entry: DealEntry,
    val volume: BigDecimal,
    val price: BigDecimal,
    val grossProfitLoss: BigDecimal = BigDecimal.ZERO,
    val commission: BigDecimal = BigDecimal.ZERO,
    val swap: BigDecimal = BigDecimal.ZERO,
    val fees: BigDecimal = BigDecimal.ZERO,
    val timestampMillis: Long,
    val reason: DealReason = DealReason.CLIENT
) {
    init {
        require(dealId.isNotBlank() && positionId.isNotBlank() && symbol.isNotBlank())
        require(volume >= BigDecimal.ZERO && price >= BigDecimal.ZERO)
        require(commission >= BigDecimal.ZERO && fees >= BigDecimal.ZERO)
        require(timestampMillis >= 0)
    }

    val netProfitLoss: BigDecimal
        get() = grossProfitLoss - commission - fees + swap
}

data class TradeHistoryFilter(
    val symbol: String? = null,
    val fromMillis: Long? = null,
    val toMillis: Long? = null,
    val positionId: String? = null,
    val side: PositionSide? = null
) {
    init {
        require(fromMillis == null || fromMillis >= 0)
        require(toMillis == null || toMillis >= 0)
        require(fromMillis == null || toMillis == null || fromMillis <= toMillis)
    }
}

data class TradeHistorySummary(
    val dealCount: Int,
    val grossProfitLoss: BigDecimal,
    val commission: BigDecimal,
    val swap: BigDecimal,
    val fees: BigDecimal,
    val netProfitLoss: BigDecimal,
    val winningDeals: Int,
    val losingDeals: Int
)

class TradeHistory(deals: List<TradeDeal> = emptyList()) {
    private val records = deals.toList()

    fun all(): List<TradeDeal> = records.sortedWith(
        compareByDescending<TradeDeal> { it.timestampMillis }.thenByDescending { it.dealId }
    )

    fun filter(filter: TradeHistoryFilter = TradeHistoryFilter()): List<TradeDeal> =
        all().filter { deal ->
            (filter.symbol == null || deal.symbol.equals(filter.symbol, ignoreCase = true)) &&
                (filter.positionId == null || deal.positionId == filter.positionId) &&
                (filter.side == null || deal.side == filter.side) &&
                (filter.fromMillis == null || deal.timestampMillis >= filter.fromMillis) &&
                (filter.toMillis == null || deal.timestampMillis <= filter.toMillis)
        }

    fun summary(filter: TradeHistoryFilter = TradeHistoryFilter()): TradeHistorySummary {
        val selected = filter(filter)
        val gross = selected.fold(BigDecimal.ZERO) { total, deal -> total + deal.grossProfitLoss }
        val commission = selected.fold(BigDecimal.ZERO) { total, deal -> total + deal.commission }
        val swap = selected.fold(BigDecimal.ZERO) { total, deal -> total + deal.swap }
        val fees = selected.fold(BigDecimal.ZERO) { total, deal -> total + deal.fees }
        val net = selected.fold(BigDecimal.ZERO) { total, deal -> total + deal.netProfitLoss }
        return TradeHistorySummary(
            dealCount = selected.size,
            grossProfitLoss = gross,
            commission = commission,
            swap = swap,
            fees = fees,
            netProfitLoss = net,
            winningDeals = selected.count { it.netProfitLoss > BigDecimal.ZERO },
            losingDeals = selected.count { it.netProfitLoss < BigDecimal.ZERO }
        )
    }

    fun append(deal: TradeDeal): TradeHistory {
        require(records.none { it.dealId == deal.dealId }) { "Duplicate deal ID" }
        return TradeHistory(records + deal)
    }
}
