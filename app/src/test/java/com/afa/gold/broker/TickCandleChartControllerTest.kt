package com.afa.gold.broker

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.NonCancellable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TickCandleChartControllerTest {

    @Test
    fun publishesCompletedBrokerCandlesAndRetainsHistoryOnStop() = runBlocking {
        var subscriptions = 0
        val port = TickDataPort { symbol, onTick ->
            subscriptions += 1
            onTick(MarketTick(symbol, subscriptions * 1_000L, 2_600.10, 1.0, TickPriceBasis.BID))
            onTick(MarketTick(symbol, subscriptions * 1_000L + 1, 2_600.20, 1.0, TickPriceBasis.BID))
            awaitCancellation()
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val store = TickCandleChartStore(ticksPerCandle = 2)
        val controller = TickCandleChartController(scope, port, store)

        try {
            val firstJob = controller.start()
            assertSame(firstJob, controller.start())
            assertEquals(1, subscriptions)
            assertEquals(1, controller.snapshots.value.candles.size)

            controller.stop()
            firstJob.join()

            assertTrue(firstJob.isCancelled)
            assertEquals(1, controller.snapshots.value.candles.size)
            assertEquals(TickCandleState.Disconnected, controller.snapshots.value.streamState)

            val restartedJob = controller.start()
            assertNotSame(firstJob, restartedJob)
            assertEquals(2, subscriptions)
            assertTrue(restartedJob.isActive)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun restartWaitsForCancelledSubscriptionToFinishBeforeOpeningAnother() = runBlocking {
        var activeSubscriptions = 0
        var maximumConcurrentSubscriptions = 0
        val secondSubscriptionStarted = CompletableDeferred<Unit>()
        var subscriptionCount = 0
        val port = TickDataPort { _, _ ->
            subscriptionCount += 1
            activeSubscriptions += 1
            maximumConcurrentSubscriptions = maxOf(maximumConcurrentSubscriptions, activeSubscriptions)
            if (subscriptionCount == 2) secondSubscriptionStarted.complete(Unit)
            try {
                awaitCancellation()
            } finally {
                withContext(NonCancellable) { delay(40) }
                activeSubscriptions -= 1
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val controller = TickCandleChartController(
            scope,
            port,
            TickCandleChartStore(ticksPerCandle = 2)
        )

        try {
            val first = controller.start()
            assertEquals(1, activeSubscriptions)

            controller.stop()
            val second = controller.start()
            assertNotSame(first, second)

            // Wait for the replacement subscription to begin; do not join its
            // long-lived job, which is expected to remain active until cancelled.
            secondSubscriptionStarted.await()
            assertEquals(1, maximumConcurrentSubscriptions)
            assertEquals(1, activeSubscriptions)
            assertTrue(second.isActive)
        } finally {
            scope.cancel()
        }
    }
}
