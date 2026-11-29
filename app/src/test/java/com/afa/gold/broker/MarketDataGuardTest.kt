package com.afa.gold.broker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarketDataGuardTest {
    private val guard = MarketDataGuard(maxAgeMillis = 5_000L)
    private val now = 1_000_000L

    @Test
    fun acceptsFreshValidQuoteAndCalculatesSpread() {
        val result = guard.validate(Quote("XAUUSD", 2650.10, 2650.35, now - 500), nowMillis = now)
        assertTrue(result.accepted)
        assertEquals(QuoteRejection.NONE, result.rejection)
        assertEquals(0.25, result.spread!!, 0.000001)
    }

    @Test
    fun rejectsWrongSymbol() {
        val result = guard.validate(Quote("EURUSD", 1.08, 1.081, now), nowMillis = now)
        assertFalse(result.accepted)
        assertEquals(QuoteRejection.WRONG_SYMBOL, result.rejection)
    }

    @Test
    fun rejectsStaleQuote() {
        val result = guard.validate(Quote("XAUUSD", 2650.10, 2650.35, now - 5_001), nowMillis = now)
        assertEquals(QuoteRejection.STALE_QUOTE, result.rejection)
    }

    @Test
    fun rejectsCrossedMarket() {
        val result = guard.validate(Quote("XAUUSD", 2651.0, 2650.0, now), nowMillis = now)
        assertEquals(QuoteRejection.CROSSED_MARKET, result.rejection)
    }

    @Test
    fun rejectsNonFinitePrice() {
        val result = guard.validate(Quote("XAUUSD", Double.NaN, 2650.0, now), nowMillis = now)
        assertEquals(QuoteRejection.INVALID_PRICE, result.rejection)
    }

    @Test
    fun rejectsTimestampTooFarInFuture() {
        val result = guard.validate(Quote("XAUUSD", 2650.0, 2650.2, now + 1_001), nowMillis = now)
        assertEquals(QuoteRejection.FUTURE_TIMESTAMP, result.rejection)
    }

    @Test
    fun rejectsNullQuote() {
        val result = guard.validate(null, nowMillis = now)
        assertFalse(result.accepted)
    }
}
