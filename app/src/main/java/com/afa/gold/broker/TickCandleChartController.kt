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
 *
 * The host owns the supplied CoroutineScope and decides when to start or stop
 * this controller. Only snapshots emitted by TickCandleStreamSession are exposed.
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
     * Starts one subscription. A cancelled subscription remains the owner until
     * its finally block has published Disconnected and the job has completed.
     */
    @Synchronized
    fun start(): Job {
        subscriptionJob?.let { current ->
            if (!current.isCompleted) return current
        }

        val job = ownerScope.launch(start = CoroutineStart.LAZY) {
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
