package com.afa.gold.broker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TickCandlePipelineTest {
    private fun tick(time: Long, price: Double) =
        MarketTick("XAUUSD", time, price, 1.0, TickPriceBasis.BID)

    @Test
    fun mapsOriginalTickEventsToBuildingAndCompletedStates() {
        val pipeline = TickCandlePipeline(2)
        assertEquals(TickCandleState.Building(1, 2), pipeline.onTick(tick(1_000L, 2700.0)))
        val state = pipeline.onTick(tick(1_001L, 2701.0))
        assertTrue(state is TickCandleState.CandleReady)
        assertEquals(2, (state as TickCandleState.CandleReady).candle.tickCount)
    }

    @Test
    fun rejectsInvalidTickWithoutProducingCandle() {
        val pipeline = TickCandlePipeline(1)
        val state = pipeline.onTick(tick(1_000L, Double.POSITIVE_INFINITY))
        assertEquals(TickCandleState.Rejected(TickRejection.INVALID_PRICE), state)
    }

    @Test
    fun disconnectResetsPartialCandle() {
        val pipeline = TickCandlePipeline(2)
        pipeline.onTick(tick(1_000L, 2700.0))
        pipeline.disconnect()
        assertEquals(TickCandleState.Building(1, 2), pipeline.onTick(tick(900L, 2701.0)))
    }
}
