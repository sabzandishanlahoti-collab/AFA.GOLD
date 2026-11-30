package com.afa.gold.broker

/** The exact broker field used to build the tick chart. */
enum class TickPriceBasis { BID, ASK, LAST }

/**
 * One broker-originated tick. The adapter must preserve the selected source price
 * and must not manufacture ticks from timed OHLC candles.
 */
data class MarketTick(
    val symbol: String,
    val timestampMillis: Long,
    val price: Double,
    val volume: Double,
    val priceBasis: TickPriceBasis,
    /** Optional ask side when the source provides a full quote. */
    val ask: Double? = null
)

/**
 * Streaming adapter contract. Implementations emit original broker tick events.
 * The subscription should return when cancelled or disconnected.
 */
fun interface TickDataPort {
    suspend fun subscribe(symbol: String, onTick: (MarketTick) -> Unit)
}
