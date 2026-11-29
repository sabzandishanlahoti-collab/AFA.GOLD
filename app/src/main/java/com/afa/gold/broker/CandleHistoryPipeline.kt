package com.afa.gold.broker

/**
 * Publishes only broker-provided candles that pass structural and ordering checks.
 * A missing or invalid history is never filled with synthetic values.
 */
sealed interface CandleHistoryState {
    data object Disconnected : CandleHistoryState
    data class Rejected(val reason: CandleRejection) : CandleHistoryState
    data class Verified(val candles: List<MarketCandle>) : CandleHistoryState
}

class CandleHistoryPipeline(
    private val guard: CandleDataGuard = CandleDataGuard(),
    private val expectedSymbol: String = "XAUUSD"
) {
    fun evaluate(candles: List<MarketCandle>?): CandleHistoryState {
        if (candles.isNullOrEmpty()) return CandleHistoryState.Disconnected

        var previousOpenTime = Long.MIN_VALUE
        for (candle in candles) {
            val check = guard.validate(candle)
            if (!check.accepted) return CandleHistoryState.Rejected(check.rejection)
            if (!candle.symbol.equals(expectedSymbol, ignoreCase = true)) {
                return CandleHistoryState.Rejected(CandleRejection.WRONG_SYMBOL)
            }
            if (candle.openTimeMillis <= previousOpenTime) {
                return CandleHistoryState.Rejected(CandleRejection.INVALID_TIME_RANGE)
            }
            previousOpenTime = candle.openTimeMillis
        }
        return CandleHistoryState.Verified(candles.toList())
    }
}
