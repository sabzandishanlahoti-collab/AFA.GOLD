package com.afa.gold.broker

/** Immutable chart snapshot: current stream state plus completed broker tick candles. */
data class TickCandleChartSnapshot(
    val streamState: TickCandleState,
    val candles: List<TickCandle>
)

/**
 * Keeps a bounded, newest-last history of completed tick candles.
 * Partial candles are never exposed as completed history, and disconnect resets
 * only the in-progress candle while retaining already completed broker data.
 */
class TickCandleChartStore(
    ticksPerCandle: Int,
    expectedSymbol: String = "XAUUSD",
    private val maxCandles: Int = 500
) {
    private val pipeline = TickCandlePipeline(ticksPerCandle, expectedSymbol)
    private val completed = ArrayDeque<TickCandle>()
    private var streamState: TickCandleState = TickCandleState.Disconnected

    init {
        require(maxCandles in 1..5_000) { "maxCandles must be between 1 and 5000" }
    }

    @Synchronized
    fun onTick(tick: MarketTick): TickCandleChartSnapshot {
        streamState = pipeline.onTick(tick)
        if (streamState is TickCandleState.CandleReady) {
            completed.addLast((streamState as TickCandleState.CandleReady).candle)
            while (completed.size > maxCandles) completed.removeFirst()
        }
        return snapshot()
    }

    @Synchronized
    fun disconnect(): TickCandleChartSnapshot {
        pipeline.disconnect()
        streamState = TickCandleState.Disconnected
        return snapshot()
    }

    @Synchronized
    fun snapshot(): TickCandleChartSnapshot =
        TickCandleChartSnapshot(streamState, completed.toList())
}
