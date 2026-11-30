package com.afa.gold.broker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarketDataPipelineTest {
    private val pipeline = MarketDataPipeline()
    private val now = 2_000_000L

    @Test
    fun nullQuoteIsDisconnected() {
        assertEquals(MarketDataState.Disconnected, pipeline.evaluate(null, now))
    }

    @Test
    fun validQuoteBecomesLiveDisplayState() {
        val state = pipeline.evaluate(Quote("XAUUSD", 2700.10, 2700.35, now - 250), now)
        assertTrue(state is MarketDataState.Live)
        state as MarketDataState.Live
        assertEquals(2700.10, state.bid, 0.000001)
        assertEquals(2700.35, state.ask, 0.000001)
        assertEquals(0.25, state.spread, 0.000001)
        assertEquals(250L, state.ageMillis)
        assertEquals(now - 250L, state.timestampMillis)
    }

    @Test
    fun refreshTurnsFrozenLiveQuoteIntoRejectedWhenItExpires() {
        val live = pipeline.evaluate(Quote("XAUUSD", 2700.10, 2700.35, now - 250), now)
        assertTrue(live is MarketDataState.Live)
        val refreshed = pipeline.refresh(live, now + 5_001L)
        assertEquals(MarketDataState.Rejected(QuoteRejection.STALE_QUOTE), refreshed)
    }

    @Test
    fun refreshUpdatesDisplayAgeWithoutChangingSourceTimestamp() {
        val live = pipeline.evaluate(Quote("XAUUSD", 2700.10, 2700.35, now - 250), now)
        val refreshed = pipeline.refresh(live, now + 750L)
        assertTrue(refreshed is MarketDataState.Live)
        refreshed as MarketDataState.Live
        assertEquals(1_000L, refreshed.ageMillis)
        assertEquals(now - 250L, refreshed.timestampMillis)
    }

    @Test
    fun freshSecondaryFeedReplacesExpiredPrimaryFeed() {
        val stalePrimary = pipeline.evaluate(Quote("XAUUSD", 2700.10, 2700.35, now - 6_000), now)
        val freshSecondary = pipeline.evaluate(Quote("XAUUSD", 2701.10, 2701.35, now - 100), now)
        val selected = pipeline.selectFresh(stalePrimary, freshSecondary, MarketDataState.Disconnected, now)
        assertTrue(selected is MarketDataState.Live)
        assertEquals(2701.10, (selected as MarketDataState.Live).bid, 0.000001)
    }

    @Test
    fun expiredPrimaryDoesNotBecomeLiveWhenSecondaryIsDisconnected() {
        val stalePrimary = pipeline.evaluate(Quote("XAUUSD", 2700.10, 2700.35, now - 6_000), now)
        val selected = pipeline.selectFresh(stalePrimary, MarketDataState.Disconnected, MarketDataState.Disconnected, now)
        assertEquals(MarketDataState.Rejected(QuoteRejection.STALE_QUOTE), selected)
    }

    @Test
    fun configuredBrokerSuffixIsAcceptedByQuotePipeline() {
        val brokerSymbol = "XAUUSD.a"
        val brokerPipeline = MarketDataPipeline(expectedSymbol = brokerSymbol)
        val state = brokerPipeline.evaluate(
            Quote(brokerSymbol, 2700.10, 2700.35, now),
            now
        )

        assertTrue(state is MarketDataState.Live)
        assertEquals(brokerSymbol, (state as MarketDataState.Live).symbol)
    }

    @Test
    fun bridgeTransportFailureRemainsVisibleToStatusPanel() {
        val failure = MarketDataState.Rejected(QuoteRejection.BRIDGE_UNREACHABLE)
        assertEquals(failure, pipeline.refresh(failure, now))
    }

    @Test
    fun invalidSymbolNeverBecomesLive() {
        val state = pipeline.evaluate(Quote("EURUSD", 1.08, 1.081, now), now)
        assertEquals(
            MarketDataState.Rejected(QuoteRejection.WRONG_SYMBOL),
            state
        )
    }

    @Test
    fun staleQuoteNeverBecomesLive() {
        val state = pipeline.evaluate(Quote("XAUUSD", 2700.10, 2700.35, now - 5_001), now)
        assertEquals(
            MarketDataState.Rejected(QuoteRejection.STALE_QUOTE),
            state
        )
    }

    @Test
    fun slightlyFutureQuoteHasZeroDisplayAge() {
        val state = pipeline.evaluate(Quote("XAUUSD", 2700.10, 2700.35, now + 500), now)
        assertTrue(state is MarketDataState.Live)
        assertEquals(0L, (state as MarketDataState.Live).ageMillis)
    }
}
