package com.afa.gold.broker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

class TickCandleStreamSessionTest {
    private fun tick(time: Long, price: Double) =
        MarketTick("XAUUSD", time, price, 1.0, TickPriceBasis.BID)

    private fun runImmediately(block: suspend () -> Unit): Throwable? {
        var finished = false
        var failure: Throwable? = null
        block.startCoroutine(object : Continuation<Unit> {
            override val context = EmptyCoroutineContext
            override fun resumeWith(result: Result<Unit>) {
                result.fold(
                    onSuccess = { finished = true },
                    onFailure = {
                        failure = it
                        finished = true
                    }
                )
            }
        })
        check(finished) { "Test subscription unexpectedly suspended" }
        return failure
    }

    @Test
    fun forwardsBrokerTicksAndEmitsDisconnectedSnapshotOnReturn() {
        val port = TickDataPort { _, onTick ->
            onTick(tick(1_000L, 2700.0))
            onTick(tick(1_001L, 2701.0))
        }
        val session = TickCandleStreamSession(
            port = port,
            store = TickCandleChartStore(ticksPerCandle = 2)
        )
        val snapshots = mutableListOf<TickCandleChartSnapshot>()

        val failure = runImmediately { session.collect(snapshots::add) }

        assertEquals(null, failure)
        assertEquals(3, snapshots.size)
        assertTrue(snapshots[0].streamState is TickCandleState.Building)
        assertTrue(snapshots[1].streamState is TickCandleState.CandleReady)
        assertEquals(1, snapshots[1].candles.size)
        assertTrue(snapshots[2].streamState is TickCandleState.Disconnected)
        assertEquals(1, snapshots[2].candles.size)
    }

    @Test
    fun disconnectsAndPreservesCompletedHistoryWhenSubscriptionFails() {
        val expected = IllegalStateException("broker stream failed")
        val port = TickDataPort { _, onTick ->
            onTick(tick(1_000L, 2700.0))
            onTick(tick(1_001L, 2701.0))
            throw expected
        }
        val session = TickCandleStreamSession(
            port = port,
            store = TickCandleChartStore(ticksPerCandle = 2)
        )
        val snapshots = mutableListOf<TickCandleChartSnapshot>()

        val failure = runImmediately { session.collect(snapshots::add) }

        assertTrue(failure === expected)
        val finalSnapshot = snapshots.last()
        assertTrue(finalSnapshot.streamState is TickCandleState.Disconnected)
        assertEquals(1, finalSnapshot.candles.size)
    }

    @Test
    fun rejectedBrokerTickIsPublishedAsRejectedWithoutAddingHistory() {
        val port = TickDataPort { _, onTick ->
            onTick(tick(1_000L, Double.NaN))
        }
        val session = TickCandleStreamSession(
            port = port,
            store = TickCandleChartStore(ticksPerCandle = 1)
        )
        val snapshots = mutableListOf<TickCandleChartSnapshot>()

        val failure = runImmediately { session.collect(snapshots::add) }

        assertEquals(null, failure)
        assertTrue(snapshots.first().streamState is TickCandleState.Rejected)
        assertTrue(snapshots.last().streamState is TickCandleState.Disconnected)
        assertTrue(snapshots.last().candles.isEmpty())
    }
}
