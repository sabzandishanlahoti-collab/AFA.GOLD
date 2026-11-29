package com.afa.gold.broker

/**
 * Owns one broker tick subscription and forwards immutable chart snapshots.
 * The session never creates ticks or converts timed candles into tick events.
 */
class TickCandleStreamSession(
    private val port: TickDataPort,
    private val symbol: String = "XAUUSD",
    private val store: TickCandleChartStore
) {
    private val emissionLock = Any()

    /**
     * Suspends for the lifetime of the broker subscription.
     * The final disconnected snapshot is emitted on normal return, failure, or cancellation.
     * Subscription failures are deliberately propagated to the caller.
     */
    suspend fun collect(onSnapshot: (TickCandleChartSnapshot) -> Unit) {
        try {
            port.subscribe(symbol) { tick ->
                synchronized(emissionLock) {
                    onSnapshot(store.onTick(tick))
                }
            }
        } finally {
            synchronized(emissionLock) {
                onSnapshot(store.disconnect())
            }
        }
    }
}
