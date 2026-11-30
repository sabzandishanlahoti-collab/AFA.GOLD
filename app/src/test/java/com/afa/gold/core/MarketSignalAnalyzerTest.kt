package com.afa.gold.core

import com.afa.gold.broker.Quote
import com.afa.gold.broker.TickCandle
import com.afa.gold.broker.TickPriceBasis
import org.junit.Assert.*
import org.junit.Test

class MarketSignalAnalyzerTest {
    private val analyzer = MarketSignalAnalyzer()

    private fun breakoutCandles(): List<TickCandle> {
        val candles = mutableListOf<TickCandle>()
        repeat(15) { index ->
            val time = 1_000L + index * 1_000L
            candles += candle(time, 2000.0, 2001.0, 1999.0, 2000.5)
        }
        repeat(4) { index ->
            val time = 16_000L + index * 1_000L
            candles += candle(time, 2000.2, 2001.2, 1999.9, 2001.0)
        }
        candles += candle(20_000L, 2001.0, 2002.8, 2000.8, 2002.5)
        return candles
    }

    private fun candle(time: Long, open: Double, high: Double, low: Double, close: Double) =
        TickCandle(
            symbol = "XAUUSD",
            priceBasis = TickPriceBasis.BID,
            openTimeMillis = time,
            closeTimeMillis = time,
            open = open,
            high = high,
            low = low,
            close = close,
            tickVolume = 5.0,
            tickCount = 5
        )

    private fun quote(time: Long = 30_000L) = Quote("XAUUSD", 2002.5, 2002.6, time)

    @Test
    fun alignedFlowAndRangeBreakCanProduceValidatedCandidate() {
        val result = analyzer.evaluate(breakoutCandles(), quote(), 30_000L)
        assertTrue(result.engineReports.size == EngineName.entries.size)
        assertTrue(result.engineReports.all { it.isValid && it.approval == EngineApproval.APPROVE })
        assertTrue(result.accepted)
        assertEquals(PositionSide.LONG, result.candidate?.side)
        assertEquals(0, result.rewardToRisk!!.compareTo(java.math.BigDecimal("2")))
    }

    @Test
    fun configuredBrokerSymbolWithSuffixCanProduceSignal() {
        val brokerSymbol = "XAUUSD.a"
        val candles = breakoutCandles().map { it.copy(symbol = brokerSymbol) }
        val brokerQuote = Quote(brokerSymbol, 2002.5, 2002.6, 30_000L)

        val result = analyzer.evaluate(
            candles = candles,
            quote = brokerQuote,
            nowMillis = 30_000L,
            expectedSymbol = brokerSymbol
        )

        assertTrue(result.accepted)
        assertEquals(brokerSymbol, result.candidate?.symbol)
    }

    @Test
    fun insufficientCandlesKeepAllEnginesPending() {
        val result = analyzer.evaluate(breakoutCandles().take(10), quote(), 30_000L)
        assertFalse(result.accepted)
        assertTrue(result.engineReports.all { !it.isValid && it.approval == EngineApproval.PENDING })
    }

    @Test
    fun staleQuotePreventsCandidateApproval() {
        val result = analyzer.evaluate(breakoutCandles(), quote(1_000L), 30_000L)
        assertFalse(result.accepted)
        assertTrue(result.engineReports.all { !it.isValid && it.approval == EngineApproval.PENDING })
    }

    @Test
    fun revalidationExpiresSignalWithoutRenewingItsLifetime() {
        val initial = analyzer.evaluate(breakoutCandles(), quote(), 30_000L)
        assertTrue(initial.accepted)
        val candidateExpiry = initial.candidate!!.expiresAtMillis
        val checked = analyzer.revalidate(
            evaluation = initial,
            quote = quote(candidateExpiry - 100L),
            latestCandleCloseTimeMillis = 20_000L,
            nowMillis = candidateExpiry
        )
        assertFalse(checked.accepted)
        assertEquals(SignalRejection.SIGNAL_EXPIRED, checked.rejection)
        assertEquals(candidateExpiry, checked.candidate?.expiresAtMillis)
    }

    @Test
    fun revalidationRejectsCandidateWhenCompletedCandlesBecomeStale() {
        val initial = analyzer.evaluate(breakoutCandles(), quote(), 30_000L)
        assertTrue(initial.accepted)
        val checked = analyzer.revalidate(
            evaluation = initial,
            quote = quote(30_500L),
            latestCandleCloseTimeMillis = 20_000L,
            nowMillis = 80_001L
        )
        assertFalse(checked.accepted)
        assertNull(checked.candidate)
        assertEquals(SignalRejection.STALE_MARKET_DATA, checked.rejection)
        assertTrue(checked.engineReports.all { it.approval == EngineApproval.PENDING })
    }

    @Test
    fun revalidationRejectsWhenExecutableQuoteChanges() {
        val initial = analyzer.evaluate(breakoutCandles(), quote(), 30_000L)
        assertTrue(initial.accepted)
        val movedQuote = Quote("XAUUSD", 2003.0, 2003.1, 30_500L)
        val checked = analyzer.revalidate(
            evaluation = initial,
            quote = movedQuote,
            latestCandleCloseTimeMillis = 20_000L,
            nowMillis = 30_500L
        )
        assertFalse(checked.accepted)
        assertEquals(SignalRejection.ENTRY_NOT_CURRENT_EXECUTABLE_PRICE, checked.rejection)
    }

    @Test
    fun revalidationMovesReportsToPendingWhenQuoteBecomesStale() {
        val initial = analyzer.evaluate(breakoutCandles(), quote(), 30_000L)
        assertTrue(initial.accepted)
        val checked = analyzer.revalidate(
            evaluation = initial,
            quote = quote(30_000L),
            latestCandleCloseTimeMillis = 30_000L,
            nowMillis = 36_001L
        )
        assertFalse(checked.accepted)
        assertNull(checked.candidate)
        assertEquals(SignalRejection.STALE_MARKET_DATA, checked.rejection)
        assertTrue(checked.engineReports.all { !it.isValid && it.approval == EngineApproval.PENDING })
    }

    @Test
    fun rejectedEvaluationCannotKeepOldApprovalsAfterMarketDataGoesStale() {
        val initial = analyzer.evaluate(breakoutCandles(), quote(), 30_000L)
        assertTrue(initial.accepted)
        val rejected = initial.copy(accepted = false, candidate = null, rejection = SignalRejection.NO_CANDIDATE)
        val checked = analyzer.revalidate(
            evaluation = rejected,
            quote = quote(30_000L),
            latestCandleCloseTimeMillis = 30_000L,
            nowMillis = 36_001L
        )
        assertEquals(SignalRejection.STALE_MARKET_DATA, checked.rejection)
        assertTrue(checked.engineReports.all { it.approval == EngineApproval.PENDING })
    }

    @Test
    fun normalGoldSpreadCanPassTheCostFilterWhenRangeAndRiskSupportIt() {
        val moderateSpread = Quote("XAUUSD", 2002.1, 2002.5, 30_000L)
        val result = analyzer.evaluate(breakoutCandles(), moderateSpread, 30_000L)

        assertTrue(result.accepted)
        assertEquals(
            EngineApproval.APPROVE,
            result.engineReports.single { it.engine == EngineName.LIQUIDITY }.approval
        )
    }

    @Test
    fun spreadProxyCanRejectWithoutPretendingToMeasureOrderBookLiquidity() {
        val wideSpread = Quote("XAUUSD", 2002.0, 2002.6, 30_000L)
        val result = analyzer.evaluate(breakoutCandles(), wideSpread, 30_000L)
        assertFalse(result.accepted)
        val liquidity = result.engineReports.single { it.engine == EngineName.LIQUIDITY }
        assertEquals(EngineApproval.REJECT, liquidity.approval)
        assertTrue(liquidity.summary.contains("Spread-cost proxy"))
    }

    @Test
    fun noRangeBreakCannotBePublished() {
        val candles = breakoutCandles().toMutableList()
        candles[candles.lastIndex] = candle(20_000L, 2000.5, 2001.1, 2000.2, 2000.8)
        val result = analyzer.evaluate(candles, Quote("XAUUSD", 2000.8, 2000.9, 30_000L), 30_000L)
        assertFalse(result.accepted)
        assertEquals(
            EngineApproval.REJECT,
            result.engineReports.single { it.engine == EngineName.STRUCTURE }.approval
        )
    }
}
