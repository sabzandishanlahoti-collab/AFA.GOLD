package com.afa.gold.broker

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Lifecycle-neutral state holder for a single broker tick-chart subscription.
 * The host owns the supplied CoroutineScope and decides when to start or stop.
 */
class TickCandleChartController(
    scope: CoroutineScope,
    port: TickDataPort,
    store: TickCandleChartStore,
    symbol: String = "XAUUSD"
) {
    private val session = TickCandleStreamSession(port, symbol, store)
    private val mutableSnapshots = MutableStateFlow(store.snapshot())
    val snapshots: StateFlow<TickCandleChartSnapshot> = mutableSnapshots.asStateFlow()

    private val ownerScope = scope
    private var subscriptionJob: Job? = null

    /**
     * Starts one subscription. If a cancelled subscription is still unwinding,
     * the replacement waits for it to finish before subscribing. This prevents
     * overlapping broker streams even when start() follows stop() immediately.
     */
    @Synchronized
    fun start(): Job {
        val previous = subscriptionJob
        if (previous?.isActive == true) return previous

        val predecessor = previous?.takeIf { !it.isCompleted }
        val job = ownerScope.launch(start = CoroutineStart.LAZY) {
            predecessor?.join()
            session.collect { snapshot -> mutableSnapshots.value = snapshot }
        }
        subscriptionJob = job
        job.invokeOnCompletion {
            synchronized(this) {
                if (subscriptionJob === job) subscriptionJob = null
            }
        }
        job.start()
        return job
    }

    /** Cancels the active broker subscription; completed candle history is retained. */
    @Synchronized
    fun stop() {
        subscriptionJob?.cancel()
    }
}
