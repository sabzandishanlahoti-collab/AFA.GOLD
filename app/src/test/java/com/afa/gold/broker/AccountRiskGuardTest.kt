package com.afa.gold.broker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountRiskGuardTest {
    private val guard = AccountRiskGuard()

    @Test
    fun acceptsValidAccountSnapshot() {
        val result = guard.validate(AccountSnapshot(1_000.0, 750.0, "USD", 900.0))
        assertTrue(result.accepted)
        assertEquals(AccountRejection.NONE, result.rejection)
    }

    @Test
    fun acceptsMissingBalanceWithoutInventingIt() {
        val result = guard.validate(AccountSnapshot(1_000.0, 750.0, "USD"))
        assertTrue(result.accepted)
    }

    @Test
    fun rejectsInvalidBalance() {
        assertEquals(
            AccountRejection.INVALID_BALANCE,
            guard.validate(AccountSnapshot(1_000.0, 750.0, "USD", Double.NaN)).rejection
        )
        assertEquals(
            AccountRejection.INVALID_BALANCE,
            guard.validate(AccountSnapshot(1_000.0, 750.0, "USD", -0.01)).rejection
        )
    }

    @Test
    fun rejectsMissingAccount() {
        assertEquals(AccountRejection.MISSING_ACCOUNT, guard.validate(null).rejection)
    }

    @Test
    fun rejectsNonPositiveEquity() {
        assertEquals(
            AccountRejection.INVALID_EQUITY,
            guard.validate(AccountSnapshot(0.0, 0.0, "USD")).rejection
        )
    }

    @Test
    fun rejectsNegativeFreeMargin() {
        assertEquals(
            AccountRejection.INVALID_FREE_MARGIN,
            guard.validate(AccountSnapshot(1_000.0, -1.0, "USD")).rejection
        )
    }

    @Test
    fun rejectsMissingCurrency() {
        assertEquals(
            AccountRejection.MISSING_CURRENCY,
            guard.validate(AccountSnapshot(1_000.0, 500.0, " ")).rejection
        )
    }
}
