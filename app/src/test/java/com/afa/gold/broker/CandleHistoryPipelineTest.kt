package com.afa.gold.broker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CandleHistoryPipelineTest {
    private val pipeline = CandleHistoryPipeline()
    private val first = MarketCandle("XAUUSD", 1_000L, 61_000L, 2700.0, 2705.0, 2698.0, 2703.0, 125.0)
    private val second = MarketCandle("XAUUSD", 61_000L, 121_000L, 2703.0, 2707.0, 2701.0, 2705.0, 140.0)

    @Test
    fun nullOrEmptyHistoryIsDisconnected() {
        assertEquals(CandleHistoryState.Disconnected, pipeline.evaluate(null))
        assertEquals(CandleHistoryState.Disconnected, pipeline.evaluate(emptyList()))
    }

    @Test
    fun publishesOnlyValidatedChronologicalCandles() {
        val state = pipeline.evaluate(listOf(first, second))
        assertTrue(state is CandleHistoryState.Verified)
        assertEquals(2, (state as CandleHistoryState.Verified).candles.size)
    }

    @Test
    fun rejectsInvalidCandleInHistory() {
        val state = pipeline.evaluate(listOf(first, second.copy(high = Double.NaN)))
        assertEquals(CandleHistoryState.Rejected(CandleRejection.INVALID_PRICE), state)
    }

    @Test
    fun rejectsOutOfOrderOrDuplicateOpenTimes() {
        assertEquals(
            CandleHistoryState.Rejected(CandleRejection.INVALID_TIME_RANGE),
            pipeline.evaluate(listOf(second, first))
        )
        assertEquals(
            CandleHistoryState.Rejected(CandleRejection.INVALID_TIME_RANGE),
            pipeline.evaluate(listOf(first, first))
        )
    }

    @Test
    fun rejectsUnexpectedSymbol() {
        val state = pipeline.evaluate(listOf(first.copy(symbol = "EURUSD")))
        assertEquals(CandleHistoryState.Rejected(CandleRejection.WRONG_SYMBOL), state)
    }
}
