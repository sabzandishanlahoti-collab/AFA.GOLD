package com.afa.gold.core

import com.afa.gold.broker.MarketTick
import com.afa.gold.broker.Quote
import com.afa.gold.broker.TickCandleBuilder
import com.afa.gold.broker.TickCandleUpdate
import com.afa.gold.broker.TickPriceBasis
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** End-to-end offline replay: broker-style ticks -> six-engine signal -> paper fill -> net close. */
class TickToPaperTradeReplayTest {
    @Test
    fun approvedReplaySignalOpensAndClosesPaperTradeWithBidAskAndAllCosts() {
        val bars = buildList {
            repeat(15) { add(doubleArrayOf(2000.0, 2001.0, 1999.0, 2000.5)) }
            repeat(4) { add(doubleArrayOf(2000.2, 2001.2, 1999.9, 2001.0)) }
            add(doubleArrayOf(2001.0, 2002.8, 2000.8, 2002.5))
        }
        val builder = TickCandleBuilder(ticksPerCandle = 20, expectedSymbol = "XAUUSD")
        val candles = mutableListOf<com.afa.gold.broker.TickCandle>()
        var timestamp = 1_000L
        bars.forEach { bar ->
            (listOf(bar[0], bar[1], bar[2], bar[3]) + List(16) { bar[3] }).forEach { price ->
                val update = builder.accept(
                    MarketTick("XAUUSD", timestamp++, price, 1.0, TickPriceBasis.BID)
                )
                if (update is TickCandleUpdate.Completed) candles += update.candle
            }
        }
        assertEquals(400, timestamp - 1_000L)
        assertEquals(20, candles.size)

        val now = 30_000L
        val brokerQuote = Quote("XAUUSD", bid = 2002.5, ask = 2002.6, timestampMillis = now)
        val evaluation = MarketSignalAnalyzer().evaluate(
            candles = candles,
            quote = brokerQuote,
            nowMillis = now,
            expectedSymbol = "XAUUSD"
        )
        assertTrue("Replay must produce an approved candidate: ${evaluation.engineReports}", evaluation.accepted)
        val candidate = requireNotNull(evaluation.candidate)
        assertEquals(PositionSide.LONG, candidate.side)
        assertEquals(0, candidate.entryPrice.compareTo(BigDecimal("2002.6")))

        val spec = PaperInstrumentSpec(
            symbol = "XAUUSD",
            contractMultiplier = BigDecimal("100"),
            volumeMinimum = BigDecimal("0.01"),
            volumeMaximum = BigDecimal("10"),
            volumeStep = BigDecimal("0.01"),
            tickSize = BigDecimal("0.01"),
            tickValuePerLot = BigDecimal("1"),
            quoteCurrency = "USD"
        )
        val engine = PaperTradingEngine(
            PaperTradingConfig(
                startingBalance = BigDecimal("10000"),
                currency = "USD",
                contractMultiplier = spec.contractMultiplier,
                commissionPerLotPerSide = BigDecimal("3.5"),
                feesPerLotPerSide = BigDecimal("0.5"),
                instrumentSpec = spec
            )
        )
        val entryQuote = PositionMarketQuote(BigDecimal("2002.5"), BigDecimal("2002.6"))
        val opened = PaperSignalExecutor().execute(
            evaluation = evaluation,
            engine = engine,
            volume = BigDecimal("0.10"),
            quote = entryQuote,
            quoteTimestampMillis = now,
            nowMillis = now
        )
        assertTrue("Approved signal must open a paper position: ${opened.rejection}", opened.accepted)
        val positionId = requireNotNull(opened.positionId)
        val openPosition = opened.snapshot.book.openPositions.single()
        assertEquals(0, openPosition.entryPrice.compareTo(BigDecimal("2002.6")))
        assertEquals(1, opened.snapshot.history.all().size)

        // A later executable quote closes the long at bid, not at the ask or candle close.
        val closed = engine.close(
            positionId = positionId,
            quote = PositionMarketQuote(BigDecimal("2003.6"), BigDecimal("2003.7")),
            timestampMillis = now + 1_000L
        )
        assertTrue("Paper close should be accepted", closed.accepted)
        assertTrue(closed.state.book.openPositions.isEmpty())
        assertEquals(2, closed.state.history.all().size)
        assertEquals(0, closed.state.balance.compareTo(BigDecimal("10009.2")))
        assertTrue("Final recorded result must be net positive after entry and exit costs",
            closed.state.history.summary().netProfitLoss > BigDecimal.ZERO)
        val account = engine.accountSnapshot(emptyMap())
        assertEquals(0, account.floatingNetProfitLoss.compareTo(BigDecimal.ZERO))
        assertEquals(0, account.equity.compareTo(BigDecimal("10009.2")))
    }
}
