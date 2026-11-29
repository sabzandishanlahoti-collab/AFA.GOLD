package com.afa.gold.broker

import com.afa.gold.core.PositionBook
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrokerReadOnlySnapshotServiceTest {
    private val now = 2_000_000L

    private class FakeBroker(
        var quoteResult: Quote? = Quote("XAUUSD", 2700.0, 2700.2, 1_999_900L),
        var accountResult: AccountSnapshot? = AccountSnapshot(1_200.0, 900.0, "USD", 1_150.0),
        var quoteFailure: Boolean = false,
        var accountFailure: Boolean = false
    ) : BrokerPort {
        override suspend fun quote(symbol: String): Quote? {
            if (quoteFailure) error("quote unavailable")
            return quoteResult
        }
        override suspend fun accountSnapshot(): AccountSnapshot? {
            if (accountFailure) error("account unavailable")
            return accountResult
        }
    }

    private class FakePositions(
        var result: BrokerPositionsSnapshot? = BrokerPositionsSnapshot(nowForTest, emptyList()),
        var failure: Boolean = false
    ) : BrokerPositionPort {
        override suspend fun openPositionsSnapshot(): BrokerPositionsSnapshot? {
            if (failure) error("positions unavailable")
            return result
        }
    }

    companion object {
        private const val nowForTest = 1_999_900L
    }

    @Test
    fun combinesVerifiedIndependentReadOnlySnapshots() = runBlocking {
        val service = BrokerReadOnlySnapshotService(FakeBroker(), FakePositions())
        val result = service.refresh("XAUUSD", PositionBook(), now)
        assertTrue(result.market is MarketDataState.Live)
        assertTrue(result.account is AccountDataState.Verified)
        assertTrue(result.positions is BrokerPositionDataState.Verified)
        assertTrue(result.failures.isEmpty())
    }

    @Test
    fun quoteFailureDoesNotDiscardValidAccountOrPositions() = runBlocking {
        val service = BrokerReadOnlySnapshotService(
            FakeBroker(quoteFailure = true),
            FakePositions()
        )
        val result = service.refresh("XAUUSD", PositionBook(), now)
        assertEquals(MarketDataState.Disconnected, result.market)
        assertTrue(result.account is AccountDataState.Verified)
        assertTrue(result.positions is BrokerPositionDataState.Verified)
        assertEquals(setOf(BrokerReadFailure.MARKET_DATA), result.failures)
    }

    @Test
    fun accountFailureDoesNotDiscardMarketOrPositions() = runBlocking {
        val service = BrokerReadOnlySnapshotService(
            FakeBroker(accountFailure = true),
            FakePositions()
        )
        val result = service.refresh("XAUUSD", PositionBook(), now)
        assertTrue(result.market is MarketDataState.Live)
        assertEquals(AccountDataState.Disconnected, result.account)
        assertTrue(result.positions is BrokerPositionDataState.Verified)
        assertEquals(setOf(BrokerReadFailure.ACCOUNT_DATA), result.failures)
    }

    @Test
    fun positionFailureDoesNotDiscardOtherBrokerData() = runBlocking {
        val service = BrokerReadOnlySnapshotService(
            FakeBroker(),
            FakePositions(failure = true)
        )
        val result = service.refresh("XAUUSD", PositionBook(), now)
        assertTrue(result.market is MarketDataState.Live)
        assertTrue(result.account is AccountDataState.Verified)
        assertEquals(BrokerPositionDataState.Disconnected, result.positions)
        assertEquals(setOf(BrokerReadFailure.POSITION_DATA), result.failures)
    }

    @Test
    fun invalidQuoteAndAccountRemainRejectedNotLive() = runBlocking {
        val service = BrokerReadOnlySnapshotService(
            FakeBroker(
                quoteResult = Quote("EURUSD", 1.0, 1.1, now),
                accountResult = AccountSnapshot(Double.NaN, 0.0, "USD")
            ),
            FakePositions()
        )
        val result = service.refresh("XAUUSD", PositionBook(), now)
        assertEquals(
            MarketDataState.Rejected(QuoteRejection.WRONG_SYMBOL),
            result.market
        )
        assertEquals(
            AccountDataState.Rejected(AccountRejection.INVALID_EQUITY),
            result.account
        )
        assertTrue(result.failures.isEmpty())
    }

    @Test
    fun missingBrokerValuesRemainDisconnectedWithoutInventingData() = runBlocking {
        val service = BrokerReadOnlySnapshotService(
            FakeBroker(quoteResult = null, accountResult = null),
            FakePositions(result = null)
        )
        val result = service.refresh("XAUUSD", PositionBook(), now)
        assertEquals(MarketDataState.Disconnected, result.market)
        assertEquals(AccountDataState.Disconnected, result.account)
        assertEquals(BrokerPositionDataState.Disconnected, result.positions)
        assertTrue(result.failures.isEmpty())
    }
}
