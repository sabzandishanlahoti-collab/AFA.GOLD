package com.afa.gold.broker

enum class AccountRejection {
    NONE,
    MISSING_ACCOUNT,
    INVALID_BALANCE,
    INVALID_EQUITY,
    INVALID_FREE_MARGIN,
    MISSING_CURRENCY
}

data class AccountCheck(
    val accepted: Boolean,
    val rejection: AccountRejection
)

/**
 * Basic account-data sanity gate. It does not calculate position size
 * or authorize trading.
 */
class AccountRiskGuard {
    fun validate(account: AccountSnapshot?): AccountCheck {
        if (account == null) {
            return AccountCheck(false, AccountRejection.MISSING_ACCOUNT)
        }
        if (account.balance != null && (!account.balance.isFinite() || account.balance < 0.0)) {
            return AccountCheck(false, AccountRejection.INVALID_BALANCE)
        }
        if (!account.equity.isFinite() || account.equity <= 0.0) {
            return AccountCheck(false, AccountRejection.INVALID_EQUITY)
        }
        if (!account.freeMargin.isFinite() || account.freeMargin < 0.0) {
            return AccountCheck(false, AccountRejection.INVALID_FREE_MARGIN)
        }
        if (account.currency.isBlank()) {
            return AccountCheck(false, AccountRejection.MISSING_CURRENCY)
        }
        return AccountCheck(true, AccountRejection.NONE)
    }
}
