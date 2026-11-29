package com.afa.gold.broker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountDataPipelineTest {
    private val pipeline = AccountDataPipeline()

    @Test
    fun missingSnapshotRemainsDisconnected() {
        assertEquals(AccountDataState.Disconnected, pipeline.evaluate(null))
    }

    @Test
    fun validSnapshotBecomesVerifiedReadOnlyState() {
        val state = pipeline.evaluate(AccountSnapshot(1_250.5, 800.25, " usd "))
        assertTrue(state is AccountDataState.Verified)
        assertEquals(
            AccountDataState.Verified(1_250.5, 800.25, "USD"),
            state
        )
    }

    @Test
    fun invalidEquityIsRejected() {
        assertEquals(
            AccountDataState.Rejected(AccountRejection.INVALID_EQUITY),
            pipeline.evaluate(AccountSnapshot(Double.NaN, 100.0, "USD"))
        )
    }

    @Test
    fun invalidFreeMarginIsRejected() {
        assertEquals(
            AccountDataState.Rejected(AccountRejection.INVALID_FREE_MARGIN),
            pipeline.evaluate(AccountSnapshot(1_000.0, -0.01, "USD"))
        )
    }

    @Test
    fun missingCurrencyIsRejected() {
        assertEquals(
            AccountDataState.Rejected(AccountRejection.MISSING_CURRENCY),
            pipeline.evaluate(AccountSnapshot(1_000.0, 500.0, "  "))
        )
    }
}
