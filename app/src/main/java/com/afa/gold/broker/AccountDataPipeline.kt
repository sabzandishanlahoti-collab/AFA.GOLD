package com.afa.gold.broker

/**
 * Honest read-only account state. A snapshot is exposed only after validation.
 * A null balance means the broker endpoint did not supply it; it is never
 * replaced with equity. This pipeline never grants permission to trade.
 */
sealed interface AccountDataState {
    data object Disconnected : AccountDataState
    data class Rejected(val reason: AccountRejection) : AccountDataState
    data class Verified(
        val balance: Double?,
        val equity: Double,
        val freeMargin: Double,
        val currency: String
    ) : AccountDataState
}

class AccountDataPipeline(
    private val guard: AccountRiskGuard = AccountRiskGuard()
) {
    fun evaluate(snapshot: AccountSnapshot?): AccountDataState {
        if (snapshot == null) return AccountDataState.Disconnected
        val check = guard.validate(snapshot)
        if (!check.accepted) return AccountDataState.Rejected(check.rejection)
        return AccountDataState.Verified(
            balance = snapshot.balance,
            equity = snapshot.equity,
            freeMargin = snapshot.freeMargin,
            currency = snapshot.currency.trim().uppercase()
        )
    }
}
