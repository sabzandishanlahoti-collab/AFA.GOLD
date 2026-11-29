package com.afa.gold.broker

sealed interface TickCandleState {
    data object Disconnected : TickCandleState
    data class Building(val receivedTicks: Int, val targetTicks: Int) : TickCandleState
    data class CandleReady(val candle: TickCandle) : TickCandleState
    data class Rejected(val reason: TickRejection) : TickCandleState
}

/**
 * Small state boundary between the broker tick adapter and the chart.
 * It never creates a tick; callers must pass original MarketTick events.
 */
class TickCandlePipeline(
    ticksPerCandle: Int,
    expectedSymbol: String = "XAUUSD"
) {
    private val builder = TickCandleBuilder(ticksPerCandle, expectedSymbol)

    @Synchronized
    fun onTick(tick: MarketTick): TickCandleState =
        when (val update = builder.accept(tick)) {
            is TickCandleUpdate.InProgress ->
                TickCandleState.Building(update.receivedTicks, update.targetTicks)
            is TickCandleUpdate.Completed ->
                TickCandleState.CandleReady(update.candle)
            is TickCandleUpdate.Rejected ->
                TickCandleState.Rejected(update.reason)
        }

    @Synchronized
    fun disconnect() {
        builder.reset()
    }
}
