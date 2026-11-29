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
    fun validSnapshotPreservesBrokerBalanceAndNormalizesCurrency() {
        val state = pipeline.evaluate(AccountSnapshot(1_250.5, 800.25, " usd ", 1_300.0))
        assertTrue(state is AccountDataState.Verified)
        assertEquals(
            AccountDataState.Verified(1_300.0, 1_250.5, 800.25, "USD"),
            state
        )
    }

    @Test
    fun missingBalanceStaysUnavailableInsteadOfUsingEquity() {
        val state = pipeline.evaluate(AccountSnapshot(1_250.5, 800.25, "USD"))
        assertEquals(
            AccountDataState.Verified(null, 1_250.5, 800.25, "USD"),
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
    fun invalidBalanceIsRejected() {
        assertEquals(
            AccountDataState.Rejected(AccountRejection.INVALID_BALANCE),
            pipeline.evaluate(AccountSnapshot(1_000.0, 500.0, "USD", Double.POSITIVE_INFINITY))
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
