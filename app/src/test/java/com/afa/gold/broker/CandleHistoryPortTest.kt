package com.afa.gold.broker

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CandleHistoryPortTest {
    private fun request(
        symbol: String = "XAUUSD",
        timeframe: String = "M1",
        from: Long = 1_000L,
        to: Long = 61_000L,
        limit: Int = 100
    ) = CandleHistoryRequest(symbol, timeframe, from, to, limit)

    @Test
    fun acceptsValidXauUsdHistoryRequest() {
        assertTrue(request().isValid())
    }

    @Test
    fun rejectsUnexpectedSymbol() {
        assertFalse(request(symbol = "EURUSD").isValid())
    }

    @Test
    fun rejectsBlankTimeframe() {
        assertFalse(request(timeframe = " ").isValid())
    }

    @Test
    fun rejectsInvalidTimeRange() {
        assertFalse(request(from = 61_000L, to = 61_000L).isValid())
        assertFalse(request(from = 70_000L, to = 61_000L).isValid())
        assertFalse(request(from = 0L).isValid())
    }

    @Test
    fun rejectsNonPositiveLimit() {
        assertFalse(request(limit = 0).isValid())
        assertFalse(request(limit = -1).isValid())
    }
}
