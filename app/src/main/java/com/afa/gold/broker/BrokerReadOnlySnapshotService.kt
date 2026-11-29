package com.afa.gold.broker

import com.afa.gold.core.PositionBook

enum class BrokerReadFailure {
    MARKET_DATA,
    ACCOUNT_DATA,
    POSITION_DATA
}

/**
 * One read-only refresh cycle. Each endpoint fails independently so a quote
 * outage does not erase a valid account snapshot, and vice versa.
 */
data class BrokerReadOnlySnapshot(
    val capturedAtMillis: Long,
    val market: MarketDataState,
    val account: AccountDataState,
    val positions: BrokerPositionDataState,
    val failures: Set<BrokerReadFailure>
)

/**
 * Coordinates existing broker ports and validation pipelines.
 *
 * This service never submits orders, changes the local position ledger,
 * invents missing fields, or treats a successful read as trade permission.
 */
class BrokerReadOnlySnapshotService(
    private val broker: BrokerPort,
    private val positionPort: BrokerPositionPort,
    private val marketPipeline: MarketDataPipeline = MarketDataPipeline(),
    private val accountPipeline: AccountDataPipeline = AccountDataPipeline(),
    private val positionPipeline: BrokerPositionDataPipeline = BrokerPositionDataPipeline()
) {
    suspend fun refresh(
        symbol: String,
        localBook: PositionBook,
        nowMillis: Long
    ): BrokerReadOnlySnapshot {
        require(symbol.isNotBlank())
        val failures = linkedSetOf<BrokerReadFailure>()

        val quote = try {
            broker.quote(symbol)
        } catch (_: Exception) {
            failures += BrokerReadFailure.MARKET_DATA
            null
        }

        val account = try {
            broker.accountSnapshot()
        } catch (_: Exception) {
            failures += BrokerReadFailure.ACCOUNT_DATA
            null
        }

        val positions = try {
            positionPort.openPositionsSnapshot()
        } catch (_: Exception) {
            failures += BrokerReadFailure.POSITION_DATA
            null
        }

        return BrokerReadOnlySnapshot(
            capturedAtMillis = nowMillis,
            market = marketPipeline.evaluate(quote, nowMillis),
            account = accountPipeline.evaluate(account),
            positions = positionPipeline.evaluate(positions, localBook, nowMillis),
            failures = failures
        )
    }
}
