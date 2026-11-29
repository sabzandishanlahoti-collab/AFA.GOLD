package com.afa.gold.broker

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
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

    /** Starts one subscription; repeated calls while active reuse the same job. */
    @Synchronized
    fun start(): Job {
        subscriptionJob?.takeIf { it.isActive }?.let { return it }
        return ownerScope.launch {
            session.collect { snapshot -> mutableSnapshots.value = snapshot }
        }.also { subscriptionJob = it }
    }

    /** Cancels the broker subscription. The session publishes Disconnected in finally. */
    @Synchronized
    fun stop() {
        subscriptionJob?.cancel()
        subscriptionJob = null
    }
}
