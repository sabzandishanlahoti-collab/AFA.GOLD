package com.afa.gold.broker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CandleDataGuardTest {
    private val guard = CandleDataGuard()
    private val valid = MarketCandle(
        symbol = "XAUUSD",
        openTimeMillis = 1_000L,
        closeTimeMillis = 61_000L,
        open = 2700.0,
        high = 2705.0,
        low = 2698.0,
        close = 2703.0,
        volume = 125.0
    )

    @Test
    fun acceptsStructurallyValidBrokerCandle() {
        assertTrue(guard.validate(valid).accepted)
    }

    @Test
    fun rejectsWrongSymbol() {
        assertEquals(CandleRejection.WRONG_SYMBOL,
            guard.validate(valid.copy(symbol = "EURUSD")).rejection)
    }

    @Test
    fun rejectsInvalidTimeRange() {
        assertEquals(CandleRejection.INVALID_TIME_RANGE,
            guard.validate(valid.copy(closeTimeMillis = valid.openTimeMillis)).rejection)
    }

    @Test
    fun rejectsNonFinitePrice() {
        assertEquals(CandleRejection.INVALID_PRICE,
            guard.validate(valid.copy(high = Double.NaN)).rejection)
    }

    @Test
    fun rejectsInconsistentHighLow() {
        assertEquals(CandleRejection.INCONSISTENT_OHLC,
            guard.validate(valid.copy(high = 2699.0)).rejection)
    }

    @Test
    fun rejectsNegativeOrNonFiniteVolume() {
        assertEquals(CandleRejection.INVALID_VOLUME,
            guard.validate(valid.copy(volume = -1.0)).rejection)
        assertEquals(CandleRejection.INVALID_VOLUME,
            guard.validate(valid.copy(volume = Double.POSITIVE_INFINITY)).rejection)
    }

    @Test
    fun rejectsNullCandle() {
        assertEquals(CandleRejection.INVALID_TIME_RANGE, guard.validate(null).rejection)
    }
}
