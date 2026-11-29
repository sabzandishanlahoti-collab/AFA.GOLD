package com.afa.gold.broker

data class Quote(val symbol: String, val bid: Double, val ask: Double, val timestampMillis: Long)

/**
 * Read-only account snapshot. Balance is nullable because some broker APIs
 * expose equity and free margin but omit balance from this endpoint.
 * A missing balance must remain missing; adapters must never substitute equity.
 */
data class AccountSnapshot(
    val equity: Double,
    val freeMargin: Double,
    val currency: String,
    val balance: Double? = null
)

interface BrokerPort {
    suspend fun quote(symbol: String): Quote?
    suspend fun accountSnapshot(): AccountSnapshot?
    // No order placement method in this foundation milestone.
}

/**
 * A complete, read-only broker position snapshot. The adapter must return
 * null when it cannot provide an authoritative snapshot.
 */
data class BrokerPositionsSnapshot(
    val asOfMillis: Long,
    val positions: List<com.afa.gold.core.BrokerPositionSnapshot>
)

/**
 * Read-only position endpoint. It is intentionally separate from order
 * routing; this interface cannot place, modify, or close orders.
 */
interface BrokerPositionPort {
    suspend fun openPositionsSnapshot(): BrokerPositionsSnapshot?
}
