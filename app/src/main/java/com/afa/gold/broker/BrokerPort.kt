package com.afa.gold.broker

data class Quote(val symbol: String, val bid: Double, val ask: Double, val timestampMillis: Long)
data class AccountSnapshot(val equity: Double, val freeMargin: Double, val currency: String)

interface BrokerPort {
    suspend fun quote(symbol: String): Quote?
    suspend fun accountSnapshot(): AccountSnapshot?
    // No order placement method in this foundation milestone.
}
