package com.afa.gold.broker

/**
 * Explicit request for broker-supplied historical candles.
 * Times are Unix epoch milliseconds and the requested interval is [from, to).
 */
data class CandleHistoryRequest(
    val symbol: String,
    val timeframe: String,
    val fromMillis: Long,
    val toMillis: Long,
    val limit: Int
) {
    fun isValid(expectedSymbol: String = "XAUUSD"): Boolean =
        symbol.equals(expectedSymbol, ignoreCase = true) &&
            timeframe.isNotBlank() &&
            fromMillis > 0L &&
            toMillis > fromMillis &&
            limit > 0
}

/**
 * Adapter contract for an official broker/platform history source.
 *
 * Implementations must return the broker's original OHLCV values, in ascending
 * open-time order. They must not synthesize missing candles or substitute
 * another instrument. Credentials belong in secure runtime storage, never here.
 */
fun interface CandleHistoryPort {
    suspend fun fetchHistory(request: CandleHistoryRequest): List<MarketCandle>?
}
