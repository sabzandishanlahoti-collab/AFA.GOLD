package com.afa.gold.broker

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadOnlyQuotePollingSessionTest {
    private class FakeSource(private val states: List<MarketDataState>) : QuotePollingSource {
        var calls = 0
        override suspend fun quote(): MarketDataState {
            val state = states[calls.coerceAtMost(states.lastIndex)]
            calls++
            return state
        }
    }

    @Test fun emitsInitialDisconnectedThenPolledStatesAndStopsOnCancellation() = runBlocking {
        val now = System.currentTimeMillis()
        val live = MarketDataState.Live("XAUUSD", 2000.0, 2000.5, 0.5, 0, now)
        val source = FakeSource(listOf(live, MarketDataState.Disconnected))
        val session = ReadOnlyQuotePollingSession(source, intervalMillis = 500)
        val emitted = mutableListOf<MarketDataState>()
        runCatching {
            session.collect { state ->
                emitted += state
                if (emitted.size == 3) throw StopCollection
            }
        }
        assertEquals(2, source.calls)
        assertTrue(emitted[0] is MarketDataState.Disconnected)
        assertTrue(emitted[1] is MarketDataState.Live)
        assertTrue(emitted[2] is MarketDataState.Disconnected)
    }

    @Test fun rejectsTooFastPollingInterval() {
        assertTrue(runCatching {
            ReadOnlyQuotePollingSession(FakeSource(listOf(MarketDataState.Disconnected)), 499)
        }.isFailure)
    }

    private object StopCollection : RuntimeException()
}
