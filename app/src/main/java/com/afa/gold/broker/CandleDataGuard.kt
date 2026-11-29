package com.afa.gold.broker

/**
 * A broker-supplied OHLCV candle. Values are never synthesized by this model.
 */
data class MarketCandle(
    val symbol: String,
    val openTimeMillis: Long,
    val closeTimeMillis: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double
)

enum class CandleRejection {
    NONE,
    WRONG_SYMBOL,
    INVALID_TIME_RANGE,
    INVALID_PRICE,
    INCONSISTENT_OHLC,
    INVALID_VOLUME,
    INVALID_REQUEST,
    INVALID_RESPONSE,
    SOURCE_FAILURE
}

data class CandleCheck(
    val accepted: Boolean,
    val rejection: CandleRejection
)

/**
 * Structural validation only. It does not infer missing candles or create chart values.
 */
class CandleDataGuard(
    private val expectedSymbol: String = "XAUUSD"
) {
    fun validate(candle: MarketCandle?): CandleCheck {
        if (candle == null) return CandleCheck(false, CandleRejection.INVALID_TIME_RANGE)
        if (!candle.symbol.equals(expectedSymbol, ignoreCase = true)) {
            return CandleCheck(false, CandleRejection.WRONG_SYMBOL)
        }
        if (candle.openTimeMillis <= 0L || candle.closeTimeMillis <= candle.openTimeMillis) {
            return CandleCheck(false, CandleRejection.INVALID_TIME_RANGE)
        }
        val prices = listOf(candle.open, candle.high, candle.low, candle.close)
        if (prices.any { !it.isFinite() || it <= 0.0 }) {
            return CandleCheck(false, CandleRejection.INVALID_PRICE)
        }
        if (candle.high < maxOf(candle.open, candle.close, candle.low) ||
            candle.low > minOf(candle.open, candle.close, candle.high)
        ) {
            return CandleCheck(false, CandleRejection.INCONSISTENT_OHLC)
        }
        if (!candle.volume.isFinite() || candle.volume < 0.0) {
            return CandleCheck(false, CandleRejection.INVALID_VOLUME)
        }
        return CandleCheck(true, CandleRejection.NONE)
    }
}
