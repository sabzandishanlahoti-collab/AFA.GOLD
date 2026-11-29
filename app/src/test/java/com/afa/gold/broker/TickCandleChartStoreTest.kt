package com.afa.gold.broker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TickCandleChartStoreTest {
    private fun tick(time: Long, price: Double) =
        MarketTick("XAUUSD", time, price, 1.0, TickPriceBasis.BID)

    @Test
    fun exposesOnlyCompletedCandles() {
        val store = TickCandleChartStore(ticksPerCandle = 2)
        val first = store.onTick(tick(1_000L, 2700.0))
        assertTrue(first.candles.isEmpty())
        assertTrue(first.streamState is TickCandleState.Building)

        val second = store.onTick(tick(1_001L, 2701.0))
        assertEquals(1, second.candles.size)
        assertEquals(2, second.candles.single().tickCount)
        assertTrue(second.streamState is TickCandleState.CandleReady)
    }

    @Test
    fun retainsNewestCandlesWithinConfiguredLimit() {
        val store = TickCandleChartStore(ticksPerCandle = 1, maxCandles = 2)
        store.onTick(tick(1_000L, 2700.0))
        store.onTick(tick(1_001L, 2701.0))
        val snapshot = store.onTick(tick(1_002L, 2702.0))

        assertEquals(2, snapshot.candles.size)
        assertEquals(2701.0, snapshot.candles[0].close, 0.0)
        assertEquals(2702.0, snapshot.candles[1].close, 0.0)
    }

    @Test
    fun disconnectDropsPartialCandleButKeepsCompletedHistory() {
        val store = TickCandleChartStore(ticksPerCandle = 2)
        store.onTick(tick(1_000L, 2700.0))
        store.onTick(tick(1_001L, 2701.0))
        store.onTick(tick(1_002L, 2702.0))

        val disconnected = store.disconnect()
        assertTrue(disconnected.streamState is TickCandleState.Disconnected)
        assertEquals(1, disconnected.candles.size)

        val next = store.onTick(tick(2_000L, 2710.0))
        assertTrue(next.streamState is TickCandleState.Building)
        assertEquals(1, next.candles.size)
    }

    @Test
    fun rejectedTickDoesNotChangeCompletedHistory() {
        val store = TickCandleChartStore(ticksPerCandle = 1)
        store.onTick(tick(1_000L, 2700.0))
        val snapshot = store.onTick(tick(1_001L, Double.NaN))

        assertTrue(snapshot.streamState is TickCandleState.Rejected)
        assertEquals(1, snapshot.candles.size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidHistoryLimit() {
        TickCandleChartStore(ticksPerCandle = 1, maxCandles = 0)
    }
}
