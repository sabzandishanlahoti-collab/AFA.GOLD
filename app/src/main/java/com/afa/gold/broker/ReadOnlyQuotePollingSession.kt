package com.afa.gold.broker

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive

/** Minimal read-only quote source contract for polling and deterministic tests. */
interface QuotePollingSource {
    suspend fun quote(): MarketDataState
}

/**
 * Lifecycle-bound polling session for the HTTPS read-only quote adapter.
 * Emits only accepted quote states or explicit disconnected/rejected states.
 * This is not an MT5 native tick stream and cannot submit orders.
 */
class ReadOnlyQuotePollingSession(
    private val bridge: QuotePollingSource,
    private val intervalMillis: Long = 1_000L,
    private val pipeline: MarketDataPipeline = MarketDataPipeline()
) {
    init {
        require(intervalMillis >= 500L) { "Polling interval must be at least 500 ms." }
    }

    suspend fun collect(onState: (MarketDataState) -> Unit) {
        onState(MarketDataState.Disconnected)
        try {
            while (true) {
                val cycleStartedNanos = System.nanoTime()
                val result = try {
                    bridge.quote()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    MarketDataState.Disconnected
                }
                onState(pipeline.refresh(result, System.currentTimeMillis()))
                val elapsedMillis = (System.nanoTime() - cycleStartedNanos) / 1_000_000L
                val remainingMillis = intervalMillis - elapsedMillis
                if (remainingMillis > 0L) delay(remainingMillis)
            }
        } finally {
            // Do not leave the UI holding a stale LIVE state after lifecycle cancellation.
            if (!currentCoroutineContext().isActive) onState(MarketDataState.Disconnected)
        }
    }
}
