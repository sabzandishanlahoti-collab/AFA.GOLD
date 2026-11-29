package com.afa.gold.broker

/** A completed candle formed from exactly [tickCount] broker tick events. */
data class TickCandle(
    val symbol: String,
    val priceBasis: TickPriceBasis,
    val openTimeMillis: Long,
    val closeTimeMillis: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val tickVolume: Double,
    val tickCount: Int
)

sealed interface TickCandleUpdate {
    data class InProgress(val receivedTicks: Int, val targetTicks: Int) : TickCandleUpdate
    data class Completed(val candle: TickCandle) : TickCandleUpdate
    data class Rejected(val reason: TickRejection) : TickCandleUpdate
}

enum class TickRejection {
    WRONG_SYMBOL,
    INVALID_TIMESTAMP,
    OUT_OF_ORDER_TIMESTAMP,
    INVALID_PRICE,
    INVALID_VOLUME,
    PRICE_BASIS_CHANGED
}

/**
 * Deterministic tick-count aggregation. Every accepted broker event counts once,
 * including same-price events. No timer candles or synthetic ticks are used.
 */
class TickCandleBuilder(
    private val ticksPerCandle: Int,
    private val expectedSymbol: String = "XAUUSD"
) {
    private var basis: TickPriceBasis? = null
    private var openTime = 0L
    private var lastTime = 0L
    private var open = 0.0
    private var high = 0.0
    private var low = 0.0
    private var close = 0.0
    private var volume = 0.0
    private var count = 0

    init {
        require(ticksPerCandle in 1..100_000) { "ticksPerCandle must be between 1 and 100000" }
    }

    @Synchronized
    fun accept(tick: MarketTick): TickCandleUpdate {
        if (!tick.symbol.equals(expectedSymbol, ignoreCase = true)) {
            return TickCandleUpdate.Rejected(TickRejection.WRONG_SYMBOL)
        }
        if (tick.timestampMillis <= 0L) {
            return TickCandleUpdate.Rejected(TickRejection.INVALID_TIMESTAMP)
        }
        if (count > 0 && tick.timestampMillis < lastTime) {
            return TickCandleUpdate.Rejected(TickRejection.OUT_OF_ORDER_TIMESTAMP)
        }
        if (!tick.price.isFinite() || tick.price <= 0.0) {
            return TickCandleUpdate.Rejected(TickRejection.INVALID_PRICE)
        }
        if (!tick.volume.isFinite() || tick.volume < 0.0) {
            return TickCandleUpdate.Rejected(TickRejection.INVALID_VOLUME)
        }
        if (count > 0 && tick.priceBasis != basis) {
            return TickCandleUpdate.Rejected(TickRejection.PRICE_BASIS_CHANGED)
        }
        val accumulatedVolume = volume + tick.volume
        if (!accumulatedVolume.isFinite()) {
            return TickCandleUpdate.Rejected(TickRejection.INVALID_VOLUME)
        }

        if (count == 0) {
            basis = tick.priceBasis
            openTime = tick.timestampMillis
            open = tick.price
            high = tick.price
            low = tick.price
            volume = 0.0
        }

        close = tick.price
        high = maxOf(high, tick.price)
        low = minOf(low, tick.price)
        lastTime = tick.timestampMillis
        volume = accumulatedVolume
        count += 1

        if (count < ticksPerCandle) {
            return TickCandleUpdate.InProgress(count, ticksPerCandle)
        }

        val completed = TickCandle(
            symbol = expectedSymbol,
            priceBasis = requireNotNull(basis),
            openTimeMillis = openTime,
            closeTimeMillis = lastTime,
            open = open,
            high = high,
            low = low,
            close = close,
            tickVolume = volume,
            tickCount = count
        )
        reset()
        return TickCandleUpdate.Completed(completed)
    }

    @Synchronized
    fun reset() {
        basis = null
        openTime = 0L
        lastTime = 0L
        open = 0.0
        high = 0.0
        low = 0.0
        close = 0.0
        volume = 0.0
        count = 0
    }
}
