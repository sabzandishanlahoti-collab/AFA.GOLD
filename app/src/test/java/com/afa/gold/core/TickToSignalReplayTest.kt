package com.afa.gold.core

import com.afa.gold.broker.MarketTick
import com.afa.gold.broker.Quote
import com.afa.gold.broker.TickCandleBuilder
import com.afa.gold.broker.TickCandleUpdate
import com.afa.gold.broker.TickPriceBasis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Offline deterministic replay fixture. This validates the complete
 * broker-tick -> 20-tick candle -> six-engine signal path without claiming
 * that a live broker connection or profitable market performance exists.
 */
class TickToSignalReplayTest {
    private data class Bar(
        val open: Double,
        val high: Double,
        val low: Double,
        val close: Double
    )

    @Test
    fun fourHundredReplayTicksBuildTwentyCandlesAndProduceValidatedCandidate() {
        val bars = buildList {
            repeat(15) { add(Bar(2000.0, 2001.0, 1999.0, 2000.5)) }
            repeat(4) { add(Bar(2000.2, 2001.2, 1999.9, 2001.0)) }
            add(Bar(2001.0, 2002.8, 2000.8, 2002.5))
        }

        val builder = TickCandleBuilder(ticksPerCandle = 20, expectedSymbol = "XAUUSD")
        val completed = mutableListOf<com.afa.gold.broker.TickCandle>()
        var timestamp = 1_000L
        var replayedTicks = 0

        bars.forEach { bar ->
            val prices = listOf(bar.open, bar.high, bar.low, bar.close) +
                List(16) { bar.close }
            prices.forEach { price ->
                val update = builder.accept(
                    MarketTick(
                        symbol = "XAUUSD",
                        timestampMillis = timestamp++,
                        price = price,
                        volume = 1.0,
                        priceBasis = TickPriceBasis.BID
                    )
                )
                replayedTicks++
                if (update is TickCandleUpdate.Completed) completed += update.candle
            }
        }

        assertEquals(400, replayedTicks)
        assertEquals(20, completed.size)
        assertTrue(completed.all { it.tickCount == 20 })

        val now = 30_000L
        val quote = Quote("XAUUSD", bid = 2002.5, ask = 2002.6, timestampMillis = now)
        val evaluation = MarketSignalAnalyzer().evaluate(
            candles = completed,
            quote = quote,
            nowMillis = now,
            expectedSymbol = "XAUUSD"
        )

        assertTrue("Offline replay should pass the six-engine test fixture: ${evaluation.engineReports}", evaluation.accepted)
        assertEquals(PositionSide.LONG, evaluation.candidate?.side)
        assertEquals(6, evaluation.engineReports.size)
        assertTrue(evaluation.engineReports.all { it.approval == EngineApproval.APPROVE })
    }
}
