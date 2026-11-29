package com.afa.gold.broker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TickCandleBuilderTest {
    private fun tick(time: Long, price: Double, volume: Double = 1.0) =
        MarketTick("XAUUSD", time, price, volume, TickPriceBasis.BID)

    @Test
    fun completesOnlyAfterExactTickCount() {
        val builder = TickCandleBuilder(3)
        assertEquals(TickCandleUpdate.InProgress(1, 3), builder.accept(tick(1_000L, 2700.0)))
        assertEquals(TickCandleUpdate.InProgress(2, 3), builder.accept(tick(1_001L, 2702.0)))
        val result = builder.accept(tick(1_002L, 2699.0))
        assertTrue(result is TickCandleUpdate.Completed)
        val candle = (result as TickCandleUpdate.Completed).candle
        assertEquals(3, candle.tickCount)
        assertEquals(2700.0, candle.open, 0.0)
        assertEquals(2702.0, candle.high, 0.0)
        assertEquals(2699.0, candle.low, 0.0)
        assertEquals(2699.0, candle.close, 0.0)
        assertEquals(3.0, candle.tickVolume, 0.0)
    }

    @Test
    fun samePriceEventsStillCountAsDistinctTicks() {
        val builder = TickCandleBuilder(2)
        builder.accept(tick(1_000L, 2700.0))
        val result = builder.accept(tick(1_000L, 2700.0))
        assertTrue(result is TickCandleUpdate.Completed)
        assertEquals(2, (result as TickCandleUpdate.Completed).candle.tickCount)
    }

    @Test
    fun rejectsWrongSymbolAndInvalidValues() {
        val builder = TickCandleBuilder(2)
        assertEquals(
            TickCandleUpdate.Rejected(TickRejection.WRONG_SYMBOL),
            builder.accept(tick(1_000L, 2700.0).copy(symbol = "EURUSD"))
        )
        assertEquals(
            TickCandleUpdate.Rejected(TickRejection.INVALID_PRICE),
            builder.accept(tick(1_000L, Double.NaN))
        )
        assertEquals(
            TickCandleUpdate.Rejected(TickRejection.INVALID_VOLUME),
            builder.accept(tick(1_000L, 2700.0, -1.0))
        )
    }

    @Test
    fun rejectsOutOfOrderTicksAndKeepsCurrentCandle() {
        val builder = TickCandleBuilder(2)
        builder.accept(tick(2_000L, 2700.0))
        assertEquals(
            TickCandleUpdate.Rejected(TickRejection.OUT_OF_ORDER_TIMESTAMP),
            builder.accept(tick(1_999L, 2701.0))
        )
        assertTrue(builder.accept(tick(2_001L, 2702.0)) is TickCandleUpdate.Completed)
    }

    @Test
    fun rejectsPriceBasisChangeInsideCandle() {
        val builder = TickCandleBuilder(2)
        builder.accept(tick(1_000L, 2700.0))
        assertEquals(
            TickCandleUpdate.Rejected(TickRejection.PRICE_BASIS_CHANGED),
            builder.accept(tick(1_001L, 2701.0).copy(priceBasis = TickPriceBasis.ASK))
        )
    }

    @Test
    fun rejectsAccumulatedVolumeOverflowWithoutCorruptingCandle() {
        val builder = TickCandleBuilder(2)
        assertTrue(builder.accept(tick(1_000L, 2700.0, Double.MAX_VALUE)) is TickCandleUpdate.InProgress)
        assertEquals(
            TickCandleUpdate.Rejected(TickRejection.INVALID_VOLUME),
            builder.accept(tick(1_001L, 2701.0, Double.MAX_VALUE))
        )
        val result = builder.accept(tick(1_002L, 2702.0, 0.0))
        assertTrue(result is TickCandleUpdate.Completed)
        assertEquals(Double.MAX_VALUE, (result as TickCandleUpdate.Completed).candle.tickVolume, 0.0)
        assertEquals(2, result.candle.tickCount)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidTickCountConfiguration() {
        TickCandleBuilder(0)
    }
}
