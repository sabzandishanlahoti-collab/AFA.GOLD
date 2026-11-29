package com.afa.gold.core

/**
 * A deal supplied only after the broker adapter has received an execution
 * confirmation. A signal, authorization, submitted order, or local position
 * mutation must never be converted into this type.
 */
data class BrokerDealConfirmation(val deal: TradeDeal)

enum class DealRecordingResult {
    STORED,
    ALREADY_RECORDED,
    CONFLICTING_DEAL_ID
}

/**
 * Idempotent boundary between confirmed broker executions and the durable
 * local trade journal. Persistence errors are deliberately propagated.
 */
class ConfirmedDealRecorder(private val store: TradeHistoryStore) {
    @Synchronized
    fun record(confirmation: BrokerDealConfirmation): DealRecordingResult {
        val existing = store.load().all().firstOrNull {
            it.dealId == confirmation.deal.dealId
        }
        if (existing != null) {
            return if (existing == confirmation.deal) {
                DealRecordingResult.ALREADY_RECORDED
            } else {
                DealRecordingResult.CONFLICTING_DEAL_ID
            }
        }
        store.append(confirmation.deal)
        return DealRecordingResult.STORED
    }
}
